package com.reborn.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reborn.launcher.obd.ObdManager
import kotlinx.coroutines.launch

private val codeText = mapOf(
    "P0101" to "Mass airflow sensor reading out of range",
    "P0113" to "Intake air temperature sensor signal high",
    "P0117" to "Coolant temperature sensor signal low",
    "P0118" to "Coolant temperature sensor signal high",
    "P0128" to "Engine not reaching operating temperature (often the thermostat)",
    "P0131" to "Upstream oxygen sensor voltage low",
    "P0135" to "Upstream oxygen sensor heater fault",
    "P0141" to "Downstream oxygen sensor heater fault",
    "P0171" to "Fuel mixture too lean (check for air leaks)",
    "P0172" to "Fuel mixture too rich",
    "P0300" to "Random misfire across cylinders",
    "P0301" to "Misfire in cylinder 1",
    "P0302" to "Misfire in cylinder 2",
    "P0303" to "Misfire in cylinder 3",
    "P0304" to "Misfire in cylinder 4",
    "P0325" to "Knock sensor circuit fault",
    "P0335" to "Crankshaft position sensor fault",
    "P0340" to "Camshaft position sensor fault",
    "P0401" to "Not enough exhaust gas recirculation flow",
    "P0420" to "Catalytic converter efficiency low",
    "P0441" to "Fuel vapour purge flow incorrect",
    "P0455" to "Large fuel vapour leak (check the fuel cap)",
    "P0456" to "Very small fuel vapour leak",
    "P0500" to "Vehicle speed sensor fault",
    "P0505" to "Idle control system fault",
    "P0562" to "System voltage low"
)

private fun explain(code: String): String =
    codeText[code] ?: "No description stored. Look up this code in a service manual."

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val obd by ObdManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    var codes by remember { mutableStateOf<List<String>>(emptyList()) }
    var message by remember { mutableStateOf("Codes not read yet") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }

    val values = listOf(
        "RPM" to obd.rpm, "Coolant °C" to obd.coolantC, "Speed km/h" to obd.speedKmh,
        "Load %" to obd.loadPct, "Fuel %" to obd.fuelPct, "Battery V" to obd.volts
    )

    Column(Modifier.fillMaxSize().background(PitchBlack).padding(12.dp)) {
        ScreenHeader("Engine diagnostics", onBack)
        Text(obd.status, color = TextMuted)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                values.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, value) ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .background(CardBlack).padding(12.dp)
                            ) {
                                Text(value?.toString() ?: "—", color = TextPrimary, fontSize = 24.sp)
                                Text(label, color = TextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = obd.connected && !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val result = ObdManager.readFaultCodes()
                                codes = result.orEmpty()
                                message = when {
                                    result == null -> "Could not read codes"
                                    result.isEmpty() -> "No stored fault codes"
                                    else -> "${result.size} code(s) found"
                                }
                                busy = false
                            }
                        }
                    ) { Text("Read codes") }
                    OutlinedButton(
                        enabled = obd.connected && !busy && (obd.speedKmh ?: 0) == 0,
                        onClick = { confirm = true }
                    ) { Text("Clear codes") }
                }
                Text(message, color = TextMuted, modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(codes) { code ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(code, color = LocalAccent.current, fontSize = 20.sp)
                            Text(explain(code), color = TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear fault codes?") },
            text = {
                Text("Only do this while parked, with the ignition on and engine off. It also resets emissions readiness data.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    scope.launch {
                        if (ObdManager.clearFaultCodes()) {
                            codes = emptyList()
                            message = "Codes cleared"
                        } else {
                            message = "The car did not accept the clear request"
                        }
                        busy = false
                    }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}
