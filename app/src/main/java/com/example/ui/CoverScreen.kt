package com.example.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.RedgovCrimson
import com.example.ui.theme.RedgovPink

/**
 * Tela inicial (capa) do REDGOV.
 *
 * A arte da capa fica em `res/raw/redgov_cover_b64.txt` como Base64 (texto UTF-8),
 * decodificada em tempo de execução para Bitmap. Assim a capa viaja dentro do APK
 * sem depender de rede.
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
      .background(Color(0xFF0B0710)),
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

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .background(Color(0xAA0B0710))
        .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
      Text(
        text = "BEM-VINDO A REDLAND",
        color = Color.White,
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Roleplay Urbano • Praça Central • Ponte Vermelha • Morro Redland",
        color = RedgovPink,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(14.dp))
      Button(
        onClick = onEnter,
        colors = ButtonDefaults.buttonColors(containerColor = RedgovCrimson),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp),
      ) {
        Text("ENTRAR EM REDLAND", fontWeight = FontWeight.Bold, fontSize = 16.sp)
      }
    }
  }
}
