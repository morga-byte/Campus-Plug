package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CampusScreen(onPick: (String) -> Unit) {
    var selected by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val filtered = CAMPUSES.filter { it.contains(search, ignoreCase = true) }

    Surface(modifier = Modifier.fillMaxSize().glassBackdrop(), color = androidx.compose.ui.graphics.Color.Transparent) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(Modifier.height(40.dp))
            Text(
                "Which campus are you on?",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                letterSpacing = (-0.5).sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "You'll see listings from students at your university.",
                color = TextSecondary,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search universities") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it }) { campus ->
                    val on = campus == selected
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (on) Purple.copy(alpha = 0.18f) else Surface1)
                            .border(1.dp, if (on) Purple else GlassBorder, shape)
                            .clickable { selected = campus }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            campus,
                            modifier = Modifier.weight(1f),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (on) {
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(Purple),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = "Continue",
                onClick = { onPick(selected) },
                modifier = Modifier.fillMaxWidth(),
                enabled = selected.isNotBlank()
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
