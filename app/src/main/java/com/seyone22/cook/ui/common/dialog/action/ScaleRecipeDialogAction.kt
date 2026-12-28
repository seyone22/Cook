package com.seyone22.cook.ui.common.dialog.action

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.seyone22.cook.data.DialogAction
import com.seyone22.cook.data.DialogStyle

class ScaleRecipeDialogAction(
    override val style: DialogStyle = DialogStyle.BASIC,
    override val modifier: Modifier = Modifier,
    private val itemName: String,
    private val onAdd: (Double) -> Unit,
    initialEntry: Double? = 1.0
) : DialogAction {
    override val title: String = "Scale Recipe"
    override val message: String = ""

    private val fallback = initialEntry ?: 1.0
    private var scaleText by mutableStateOf(
        if (fallback % 1.0 == 0.0) fallback.toInt().toString() else fallback.toString()
    )

    override val content: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { preset ->
                    val label = if (preset % 1.0 == 0.0) "${preset.toInt()}x" else "${preset}x"
                    val parsed = scaleText.toDoubleOrNull()
                    FilterChip(
                        selected = parsed == preset,
                        onClick = {
                            scaleText = if (preset % 1.0 == 0.0) preset.toInt().toString() else preset.toString()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = scaleText,
                onValueChange = { scaleText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("Scale multiplier (e.g. 0.5, 1.5, 2)") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    override fun onConfirm() {
        val parsed = scaleText.trim().toDoubleOrNull()?.coerceIn(0.1, 100.0) ?: fallback
        onAdd(parsed)
    }

    override fun onCancel() {}
}
