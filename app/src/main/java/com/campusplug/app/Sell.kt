package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun SellScreen(campus: String, me: FirebaseUser, onDone: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        TextButton(onClick = onDone) { Text("← Back", color = PurpleLight) }
        Text("Sell an item", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = title, onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Product name") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = price, onValueChange = { price = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Price (KSh)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        Text("Category", color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CATEGORIES) { c -> Chip(c, category == c) { category = c } }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = description, onValueChange = { description = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Description") },
            minLines = 3, shape = RoundedCornerShape(14.dp), colors = fieldColors()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = location, onValueChange = { location = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Where on campus (optional)") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors()
        )

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error!!, color = Color(0xFFFF7777), fontSize = 13.sp)
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                val p = price.toDoubleOrNull()
                when {
                    title.isBlank() -> error = "Enter a product name."
                    p == null || p < 0 -> error = "Enter a valid price."
                    category.isBlank() -> error = "Pick a category."
                    else -> {
                        loading = true
                        error = null
                        val listing = hashMapOf<String, Any>(
                            "title" to title.trim(),
                            "price" to p,
                            "category" to category,
                            "description" to description.trim(),
                            "location" to location.trim(),
                            "sellerId" to me.uid,
                            "sellerName" to (me.displayName?.takeIf { it.isNotBlank() } ?: "Student"),
                            "sellerUniversityId" to campus,
                            "visibleToUniversities" to listOf(campus),
                            "crossUniversity" to false,
                            "status" to "active",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        db.collection("listings").add(listing)
                            .addOnSuccessListener {
                                loading = false
                                onDone()
                            }
                            .addOnFailureListener {
                                loading = false
                                error = it.message ?: "Could not publish."
                            }
                    }
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Purple)
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("Publish listing", fontWeight = FontWeight.SemiBold)
        }
    }
}
