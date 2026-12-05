package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.TextureView
import com.example.engine.graphics.GhostCityRenderer
import com.example.game.simulation.GameSimulation
import com.example.game.world.GhostCityWorld

/**
 * Hardware-accelerated OpenGL ES 3.2 TextureView host paced by Android Choreographer VSync.
 * Avoids SurfaceView SurfaceSyncGroup stalls and prevents runaway GL render loops from
 * starving HWUI RenderThread during initial Activity window synchronization.
 */
@SuppressLint("ViewConstructor")
class GhostCitySurfaceView(
  context: Context,
  world: GhostCityWorld,
  private val simulation: GameSimulation,
) : TextureView(context), TextureView.SurfaceTextureListener {

  private val renderer = GhostCityRenderer(context.applicationContext, world, simulation)
  private val mainHandler = Handler(Looper.getMainLooper())
  private var renderThread: EglRenderThread? = null

  private var activePointerId = MotionEvent.INVALID_POINTER_ID
  private var lastTouchX = 0f
  private var lastTouchY = 0f

  private val vsyncCallback = object : Choreographer.FrameCallback {
    override fun doFrame(frameTimeNanos: Long) {
      val thread = renderThread ?: return
      if (!thread.isRunning()) return
      thread.onVsync()
      Choreographer.getInstance().postFrameCallback(this)
    }
  }

  init {
    isOpaque = true
    surfaceTextureListener = this
  }

  fun onResume() {
    renderThread?.setPaused(false)
    startVsyncLoop()
  }

  fun onPause() {
    stopVsyncLoop()
    renderThread?.setPaused(true)
  }

  private fun startVsyncLoop() {
    mainHandler.post {
      Choreographer.getInstance().removeFrameCallback(vsyncCallback)
      if (renderThread != null) {
        Choreographer.getInstance().postFrameCallback(vsyncCallback)
      }
    }
  }

  private fun stopVsyncLoop() {
    mainHandler.post {
      Choreographer.getInstance().removeFrameCallback(vsyncCallback)
    }
  }

  override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
    renderThread?.requestStop()
    renderThread = EglRenderThread(surface, width, height, renderer).apply {
      start()
    }
    startVsyncLoop()
  }

  override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
    renderThread?.onResize(width, height)
  }

  override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
    stopVsyncLoop()
    val thread = renderThread
    renderThread = null
    return if (thread != null) {
      thread.requestStopAndReleaseSurface()
      false
    } else {
      true
    }
  }

  override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        activePointerId = event.getPointerId(0)
        lastTouchX = event.x
        lastTouchY = event.y
        return true
      }

      MotionEvent.ACTION_MOVE -> {
        val idx = event.findPointerIndex(activePointerId)
        if (idx >= 0) {
          val x = event.getX(idx)
          val y = event.getY(idx)
          val dx = x - lastTouchX
          val dy = y - lastTouchY
          lastTouchX = x
          lastTouchY = y
          simulation.orbitCamera(dx, dy)
        }
        return true
      }

      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        return true
      }

      MotionEvent.ACTION_POINTER_UP -> {
        val pointerIndex = event.actionIndex
        if (event.getPointerId(pointerIndex) == activePointerId) {
          val newIndex = if (pointerIndex == 0) 1 else 0
          if (newIndex < event.pointerCount) {
            activePointerId = event.getPointerId(newIndex)
            lastTouchX = event.getX(newIndex)
            lastTouchY = event.getY(newIndex)
          } else {
            activePointerId = MotionEvent.INVALID_POINTER_ID
          }
        }
        return true
      }
    }
    return super.onTouchEvent(event)
  }

  private class EglRenderThread(
    private val surfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    private val renderer: GhostCityRenderer,
  ) : Thread("RedgovGLThread") {

    private val lock = Object()
    @Volatile private var running = true
    @Volatile private var releaseSurfaceOnExit = false
    private var paused = false
    private var vsyncPending = true
    private var width = initialWidth.coerceAtLeast(1)
    private var height = initialHeight.coerceAtLeast(1)
    private var sizeChanged = true

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    fun isRunning(): Boolean = running

    fun onVsync() {
      synchronized(lock) {
        vsyncPending = true
        lock.notifyAll()
      }
    }

    fun setPaused(pause: Boolean) {
      synchronized(lock) {
        paused = pause
        if (!pause) vsyncPending = true
        lock.notifyAll()
      }
    }

    fun onResize(newWidth: Int, newHeight: Int) {
      synchronized(lock) {
        width = newWidth.coerceAtLeast(1)
        height = newHeight.coerceAtLeast(1)
        sizeChanged = true
        vsyncPending = true
        lock.notifyAll()
      }
    }

    fun requestStop() {
      synchronized(lock) {
        running = false
        lock.notifyAll()
      }
    }

    fun requestStopAndReleaseSurface() {
      synchronized(lock) {
        releaseSurfaceOnExit = true
        running = false
        lock.notifyAll()
      }
    }

    override fun run() {
      if (!initEgl()) {
        Log.e("RedgovGL", "EGL initialization failed")
        releaseEgl()
        if (releaseSurfaceOnExit) {
          runCatching { surfaceTexture.release() }
        }
        return
      }
      try {
        renderer.onSurfaceCreated(null, null)
        while (true) {
          var currentW: Int
          var currentH: Int
          var needsResize: Boolean

          synchronized(lock) {
            while (running && (paused || !vsyncPending)) {
              try {
                lock.wait(100L)
              } catch (_: InterruptedException) {
                return
              }
            }
            if (!running) return
            vsyncPending = false
            currentW = width
            currentH = height
            needsResize = sizeChanged
            sizeChanged = false
          }

          if (needsResize) {
            renderer.onSurfaceChanged(null, currentW, currentH)
          }
          renderer.onDrawFrame(null)
          EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }
      } catch (t: Throwable) {
        Log.e("RedgovGL", "GL render loop aborted: ${t.message}", t)
      } finally {
        releaseEgl()
        if (releaseSurfaceOnExit) {
          runCatching { surfaceTexture.release() }
        }
      }
    }

    private fun initEgl(): Boolean {
      eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
      if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

      val version = IntArray(2)
      if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

      val configs = arrayOfNulls<EGLConfig>(1)
      val numConfigs = IntArray(1)
      val attribsEs3 = intArrayOf(
        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
        EGL14.EGL_RED_SIZE, 8,
        EGL14.EGL_GREEN_SIZE, 8,
        EGL14.EGL_BLUE_SIZE, 8,
        EGL14.EGL_ALPHA_SIZE, 8,
        EGL14.EGL_DEPTH_SIZE, 16,
        EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
        EGL14.EGL_NONE,
      )
      if (!EGL14.eglChooseConfig(eglDisplay, attribsEs3, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
        val attribsEs2 = intArrayOf(
          EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 16,
          EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
          EGL14.EGL_NONE,
        )
        if (!EGL14.eglChooseConfig(eglDisplay, attribsEs2, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
          return false
        }
      }

      val config = configs[0] ?: return false
      val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
      eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
      if (eglContext == EGL14.EGL_NO_CONTEXT) {
        val ctxEs2 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxEs2, 0)
      }
      if (eglContext == EGL14.EGL_NO_CONTEXT) return false

      val surfAttribs = intArrayOf(EGL14.EGL_NONE)
      eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfAttribs, 0)
      if (eglSurface == EGL14.EGL_NO_SURFACE) return false

      if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false
      EGL14.eglSwapInterval(eglDisplay, 0)
      return true
    }

    private fun releaseEgl() {
      if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (eglSurface != EGL14.EGL_NO_SURFACE) {
          EGL14.eglDestroySurface(eglDisplay, eglSurface)
        }
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
          EGL14.eglDestroyContext(eglDisplay, eglContext)
        }
        EGL14.eglTerminate(eglDisplay)
      }
      eglSurface = EGL14.EGL_NO_SURFACE
      eglContext = EGL14.EGL_NO_CONTEXT
      eglDisplay = EGL14.EGL_NO_DISPLAY
    }
  }
}
