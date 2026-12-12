package com.example.ui.screens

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.FinEmeraldHero
import com.example.ui.theme.FinEmeraldHeroDark
import com.example.ui.theme.FinMint

@Composable
fun AuthScreen(
    isSigningIn: Boolean,
    authError: String?,
    onGoogleSignIn: () -> Unit,
    onLaunchJudgeDemo: () -> Unit,
    onLaunchFiveYearDemo: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(FinEmeraldHero, FinEmeraldHeroDark)
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_finsight_foreground_art_1796728719529),
                contentDescription = "FinSight emblem",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.5.dp, FinMint.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "FinSight",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Indian Market Decision Lab & Portfolio Studio",
                style = MaterialTheme.typography.titleMedium,
                color = FinMint
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = "Test dated market headlines across direct NSE/BSE shares and mutual funds, simulate position sizing and SIPs, and sync your private ledger securely with Firebase.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFD5E6DF)
            )

            Spacer(Modifier.height(22.dp))

            Surface(
                shape = MaterialTheme.shapes.large,
                color = Color(0xFF103F37),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, FinMint.copy(alpha = 0.25f), MaterialTheme.shapes.large)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FeatureRow(
                        icon = Icons.Filled.Bolt,
                        title = "Test This Headline (USP)",
                        desc = "Instant rupee impact across direct shares + disclosed MF weights, with English & Marathi Gemini explanations."
                    )
                    FeatureRow(
                        icon = Icons.Filled.Insights,
                        title = "SENSEX Freshness + Signal Atlas",
                        desc = "Monotonic IST timestamp guard, NSE/BSE charts, Fund X-Ray overlap, and 16 Decision Lab tools."
                    )
                    FeatureRow(
                        icon = Icons.Filled.Shield,
                        title = "Zero-Trust Cloud Ledger",
                        desc = "Private Firestore holdings, atomic idempotent paper wallet & FY 2025–26 salary tax calculator."
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = onLaunchJudgeDemo,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FinMint,
                    contentColor = Color(0xFF04261B)
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("try_60s_judge_demo_button")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Try the 60-Second Judge Demo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))

            FilledTonalButton(
                onClick = onGoogleSignIn,
                enabled = !isSigningIn,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF1B2230)
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("google_sign_in_button")
            ) {
                if (isSigningIn) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Signing in with Google…")
                } else {
                    Icon(Icons.Filled.CloudDone, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sign in with Google (Cloud Sync)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = onLaunchFiveYearDemo,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD5E6DF)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF47786E)),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("launch_5yr_demo_button")
            ) {
                Text("Explore 5-Year Demo Portfolio (demo@gmail.com)")
            }

            if (!authError.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    color = Color(0xFF3E1924),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFB5C0),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Educational simulation & analytics platform. Not SEBI-registered investment advice.",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF91B8AD)
            )
        }
    }
}

@Composable
private fun FeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = FinMint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = Color(0xFFBFD9D0))
        }
    }
}
