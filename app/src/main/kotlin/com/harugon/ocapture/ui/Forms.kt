package com.harugon.ocapture.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.harugon.ocapture.R

/** 数値入力欄。解釈できない値は反映しない。 */
@Composable
fun NumberField(label: String, value: Double?, modifier: Modifier = Modifier, allowEmpty: Boolean = false, onChange: (Double?) -> Unit) {
    var text by remember(value) { mutableStateOf(value?.let { if (it == Math.floor(it) && kotlin.math.abs(it) < 1e9) it.toLong().toString() else it.toString() } ?: "") }
    val parsed = text.trim().toDoubleOrNull()
    val error = text.isNotBlank() && parsed == null || text.isBlank() && !allowEmpty
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t
            val p = t.trim().toDoubleOrNull()
            if (p != null) onChange(p) else if (t.isBlank() && allowEmpty) onChange(null)
        },
        label = { Text(label) },
        isError = error,
        supportingText = if (error) { { Text(stringResource(R.string.number_required)) } } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun TextInput(label: String, value: String, modifier: Modifier = Modifier, singleLine: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = singleLine, modifier = modifier.fillMaxWidth())
}
