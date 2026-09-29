package com.campusplug.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CampusScreen(onPick: (String) -> Unit) {
    var selected by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val filtered = CAMPUSES.filter { it.contains(search, ignoreCase = true) }

    Surface(modifier = Modifier.fillMaxSize(), color = Background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            Text("Choose your campus", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text("You'll see listings from your campus.", color = TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search your university") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it }) { campus ->
                    val on = campus == selected
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = campus },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (on) Purple.copy(alpha = 0.22f) else CardBackground
                        ),
                        border = BorderStroke(1.dp, if (on) Purple else GlassBorder)
                    ) {
                        Row(Modifier.padding(16.dp)) {
                            Text(if (on) "✓  " else "○  ", color = PurpleLight)
                            Text(campus, color = TextPrimary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { onPick(selected) },
                enabled = selected.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Purple)
            ) { Text("Continue", fontWeight = FontWeight.Bold) }
        }
    }
}
