package com.worddrill.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.ui.theme.WordDrillThemeTokens

@Composable
internal fun CountChooser(count: Int, onSelect: (Int) -> Unit) {
    val p = WordDrillThemeTokens.palette
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(100, 300, 1000, 0).forEach { value ->
            val active = count == value
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = if (active) p.brand else p.surface,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary else p.textPrimary,
            ) {
                Box(
                    Modifier.selectable(active, role = Role.RadioButton) { onSelect(value) }
                        .heightIn(min = 48.dp), contentAlignment = Alignment.Center,
                ) {
                    Text(if (value == 0) "全部" else value.toString(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
