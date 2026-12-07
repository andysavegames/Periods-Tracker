package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.IndianSchoolSubjectCatalog
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk

/**
 * Reusable two-field Subject + Class/Section editor paired with live-filtered Indian Class 1–12
 * quick-tap subject suggestion chips. Tapping a chip updates only the Subject field while
 * preserving any Class/Section already typed.
 */
@Composable
fun SubjectAndClassFields(
    subjectValue: String,
    onSubjectChange: (String) -> Unit,
    classValue: String,
    onClassChange: (String) -> Unit,
    subjectTestTag: String,
    classTestTag: String,
    chipTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val suggestions = remember(subjectValue) {
        IndianSchoolSubjectCatalog.suggestSubjects(subjectValue, limit = 14)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = subjectValue,
                onValueChange = onSubjectChange,
                label = { Text("Subject") },
                placeholder = { Text("e.g., VE, CI, COMPUTER") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .weight(1.45f)
                    .testTag(subjectTestTag)
            )
            OutlinedTextField(
                value = classValue,
                onValueChange = onClassChange,
                label = { Text("Class") },
                placeholder = { Text("e.g., 5A") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .weight(0.85f)
                    .testTag(classTestTag)
            )
        }

        if (suggestions.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Quick subjects (Class 1–12) • tap to fill subject",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { entry ->
                        val isExact = subjectValue.trim().equals(entry.code, ignoreCase = true)
                        AssistChip(
                            onClick = { onSubjectChange(entry.code) },
                            label = {
                                Text(
                                    text = entry.chipLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isExact) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = if (isExact) {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = BusYellow,
                                    labelColor = BusYellowDarkInk
                                )
                            } else {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("${chipTagPrefix}_${entry.code.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }
        }
    }
}
