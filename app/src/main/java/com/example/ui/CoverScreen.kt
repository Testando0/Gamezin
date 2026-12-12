package com.example.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.RioDeepTeal
import com.example.ui.theme.RioSand
import com.example.ui.theme.RioSea
import com.example.ui.theme.RioSun
import com.example.ui.theme.RioTeal
import kotlin.math.PI
import kotlin.math.sin

/**
 * Tela inicial (capa) do REDGOV — identidade Rio tropical (1.6.0).
 *
 * A arte da capa fica em `res/raw/redgov_cover_b64.txt` como Base64 (texto UTF-8),
 * decodificada em tempo de execução para Bitmap. Assim a capa viaja dentro do APK
 * sem depender de rede. Sobre a arte: gradiente teal no topo com badge,
 * faixa de ondas estilo calçadão desenhada em Canvas e card inferior
 * verde-petróleo translúcido com o botão de entrada amarelo-sol.
 */
@Composable
fun CoverScreen(onEnter: () -> Unit) {
  val context = LocalContext.current
  val coverBitmap = remember {
    runCatching {
      val b64 = context.resources.openRawResource(R.raw.redgov_cover_b64)
        .bufferedReader().use { it.readText() }.filter { !it.isWhitespace() }
      val bytes = Base64.decode(b64, Base64.DEFAULT)
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(listOf(RioSea, RioTeal, RioDeepTeal)),
      ),
  ) {
    if (coverBitmap != null) {
      Image(
        bitmap = coverBitmap,
        contentDescription = "Capa do REDGOV — cidade de Redland",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
      ) {
        Text(
          text = "REDGOV",
          color = Color.White,
          fontSize = 56.sp,
          fontWeight = FontWeight.ExtraBold,
        )
      }
    }

    // Gradiente teal no topo + badge pílula
    Box(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .height(150.dp)
        .background(
          Brush.verticalGradient(
            listOf(RioDeepTeal.copy(alpha = 0.72f), Color.Transparent),
          ),
        ),
    )
    Surface(
      color = RioDeepTeal.copy(alpha = 0.78f),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .align(Alignment.TopCenter)
        .padding(top = 28.dp)
        .border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(999.dp)),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
      ) {
        Box(
          modifier = Modifier
            .size(9.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(RioSun),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "REDGOV",
          color = RioSun,
          fontSize = 14.sp,
          fontWeight = FontWeight.ExtraBold,
        )
        Text(
          text = "  •  REDLAND",
          color = Color.White,
          fontSize = 14.sp,
          fontWeight = FontWeight.ExtraBold,
        )
      }
    }

    // Card inferior + faixa de ondas do calçadão logo acima dele
    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth(),
    ) {
      CalcadaoWaves(
        modifier = Modifier
          .fillMaxWidth()
          .height(44.dp),
      )
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
          .background(
            Brush.verticalGradient(
              listOf(
                RioDeepTeal.copy(alpha = 0.92f),
                Color(0xF2063A40),
              ),
            ),
          )
          .padding(horizontal = 22.dp, vertical = 20.dp),
      ) {
        Text(
          text = "BEM-VINDO A REDLAND",
          color = Color.White,
          fontSize = 23.sp,
          fontWeight = FontWeight.ExtraBold,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
          text = "Roleplay urbano à beira-mar: calçadão, praia, morro e a cidade inteira pra viver.",
          color = RioSand,
          fontSize = 13.sp,
          fontWeight = FontWeight.Medium,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CoverChip("CALÇADÃO")
          CoverChip("PRAIA")
          CoverChip("MORRO")
        }
        Spacer(modifier = Modifier.height(18.dp))
        Button(
          onClick = onEnter,
          colors = ButtonDefaults.buttonColors(
            containerColor = RioSun,
            contentColor = Color(0xFF3A2A00),
          ),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        ) {
          Text(
            text = "ENTRAR EM REDLAND",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun CoverChip(label: String) {
  Surface(
    color = RioTeal.copy(alpha = 0.55f),
    shape = RoundedCornerShape(999.dp),
    modifier = Modifier.border(
      1.dp,
      Color.White.copy(alpha = 0.65f),
      RoundedCornerShape(999.dp),
    ),
  ) {
    Text(
      text = label,
      color = Color.White,
      fontSize = 11.sp,
      fontWeight = FontWeight.ExtraBold,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
    )
  }
}

/**
 * Faixa de ondas estilo calçadão: curvas senoidais paralelas em
 * branco, teal e amarelo-sol sobre fundo verde-petróleo translúcido.
 */
@Composable
private fun CalcadaoWaves(modifier: Modifier = Modifier) {
  Canvas(
    modifier = modifier.background(RioDeepTeal.copy(alpha = 0.45f)),
  ) {
    val waveColors = listOf(Color.White, RioSea, RioSun, Color.White, RioTeal)
    val rows = waveColors.size
    val amplitude = size.height * 0.16f
    val wavelength = size.width / 3.2f
    for (row in 0 until rows) {
      val baseY = size.height * (row + 0.5f) / rows
      val path = Path()
      var x = 0f
      val step = 6f
      while (x <= size.width) {
        val y = baseY + sin((x / wavelength) * 2f * PI.toFloat()) * amplitude
        if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
        x += step
      }
      // Fecha a curva exatamente na borda direita
      val endY = baseY + sin((size.width / wavelength) * 2f * PI.toFloat()) * amplitude
      path.lineTo(size.width, endY)
      drawPath(
        path = path,
        color = waveColors[row].copy(alpha = 0.92f),
        style = Stroke(width = size.height * 0.09f),
      )
    }
    // Linha de areia separando as ondas do card
    drawLine(
      color = RioSand,
      start = Offset(0f, size.height - 1.5f),
      end = Offset(size.width, size.height - 1.5f),
      strokeWidth = 3f,
    )
  }
}
