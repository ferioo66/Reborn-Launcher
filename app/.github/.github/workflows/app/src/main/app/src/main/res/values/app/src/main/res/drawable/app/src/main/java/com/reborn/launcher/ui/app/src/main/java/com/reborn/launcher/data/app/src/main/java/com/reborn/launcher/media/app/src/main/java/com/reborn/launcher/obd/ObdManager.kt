package com.reborn.launcher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import com.reborn.launcher.data.ObdMode
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ObdData(
    val connected: Boolean = false,
    val status: String = "OBD off",
    val rpm: Int? = null,
    val coolantC: Int? = null,
    val speedKmh: Int? = null,
    val loadPct: Int? = null,
    val fuelPct: Int? = null,
    val volts: Float? = null
)

object ObdManager {
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(ObdData())
    val state = mutableState.asStateFlow()

    private class Link(val input: InputStream, val output: OutputStream)

    @Volatile private var link: Link? = null
    @Volatile private var socket: Closeable? = null
    private var job: Job? = null
    private var activeConfig = ""

    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<Pair<String, String>> = try {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        manager.adapter?.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address }
    } catch (e: SecurityException) {
        emptyList()
    }

    fun start(context: Context, mode: ObdMode, btAddress: String, host: String, port: Int) {
        val config = "$mode|$btAddress|$host|$port"
        if (config == activeConfig && job?.isActive == true) return
        stop()
        activeConfig = config
        if (mode == ObdMode.NONE) return
        val app = context.applicationContext
        job = scope.launch {
            while (isActive) {
                try {
                    mutableState.value = ObdData(status = "Connecting…")
                    link = if (mode == ObdMode.WIFI) openWifi(host, port) else openBluetooth(app, btAddress)
                    initialise()
                    poll()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ensureActive()
                    mutableState.value = ObdData(status = "Disconnected: ${e.message}")
                }
                close()
                delay(5000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        activeConfig = ""
        close()
        mutableState.value = ObdData()
    }

    private fun close() {
        link = null
        runCatching { socket?.close() }
        socket = null
    }

    private fun openWifi(host: String, port: Int): Link {
        val s = Socket()
        socket = s
        s.connect(InetSocketAddress(host, port), 5000)
        return Link(s.getInputStream(), s.getOutputStream())
    }

    @SuppressLint("MissingPermission")
    private fun openBluetooth(context: Context, address: String): Link {
        if (address.isBlank()) throw IOException("No adapter selected")
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter ?: throw IOException("No Bluetooth")
        val device = adapter.getRemoteDevice(address)
        runCatching { adapter.cancelDiscovery() }
        var s = device.createRfcommSocketToServiceRecord(sppUuid)
        socket = s
        try {
            s.connect()
        } catch (e: IOException) {
            runCatching { s.close() }
            s = device.createInsecureRfcommSocketToServiceRecord(sppUuid)
            socket = s
            s.connect()
        }
        return Link(s.inputStream, s.outputStream)
    }

    private suspend fun send(command: String, timeoutMs: Long = 5000): String = mutex.withLock {
        val l = link ?: throw IOException("Not connected")
        while (l.input.available() > 0) l.input.read()
        l.output.write("$command\r".toByteArray(Charsets.US_ASCII))
        l.output.flush()
        val reply = StringBuilder()
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (l.input.available() > 0) {
                val b = l.input.read()
                if (b < 0) throw IOException("Link closed")
                if (b == '>'.code) return@withLock reply.toString()
                reply.append(b.toChar())
            } else {
                delay(10)
            }
        }
        throw IOException("Adapter timed out")
    }

    private suspend fun initialise() {
        listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0").forEach {
            send(it, 8000)
            delay(100)
        }
        send("0100", 12000)
        mutableState.value = ObdData(connected = true, status = "Connected")
    }

    private suspend fun poll() {
        var cycle = 0
        while (true) {
            val rpm = readPid("0C", 2)?.let { (it[0] * 256 + it[1]) / 4 }
            val speed = readPid("0D", 1)?.get(0)
            mutableState.value = mutableState.value.copy(rpm = rpm, speedKmh = speed)
            if (cycle % 8 == 0) {
                val coolant = readPid("05", 1)?.let { it[0] - 40 }
                val load = readPid("04", 1)?.let { it[0] * 100 / 255 }
                val fuel = readPid("2F", 1)?.let { it[0] * 100 / 255 }
                val volts = parseVolts(send("ATRV"))
                mutableState.value = mutableState.value.copy(
                    coolantC = coolant, loadPct = load, fuelPct = fuel, volts = volts
                )
            }
            cycle++
            delay(100)
        }
    }

    private suspend fun readPid(pid: String, count: Int): IntArray? {
        val reply = send("01$pid")
        if (isError(reply)) return null
        val line = lines(reply).firstOrNull { it.startsWith("41$pid") } ?: return null
        val hex = line.drop(4).take(count * 2)
        if (hex.length != count * 2 || !isHex(hex)) return null
        return IntArray(count) { hex.substring(it * 2, it * 2 + 2).toInt(16) }
    }

    private fun lines(reply: String): List<String> =
        reply.split('\r', '\n').map { it.replace(" ", "").uppercase() }.filter { it.isNotEmpty() }

    private fun isHex(text: String): Boolean = text.all { it in '0'..'9' || it in 'A'..'F' }

    private fun isError(reply: String): Boolean {
        val r = reply.uppercase()
        return listOf("NO DATA", "ERROR", "UNABLE TO CONNECT", "STOPPED", "?").any { it in r }
    }

    private fun parseVolts(reply: String): Float? =
        if (isError(reply)) null
        else Regex("""(\d{1,2}\.\d+)V""").find(reply.uppercase())?.groupValues?.get(1)?.toFloatOrNull()

    /** Returns null if the codes could not be read, or an empty list if there are none. */
    suspend fun readFaultCodes(): List<String>? = withContext(Dispatchers.IO) {
        val reply = runCatching { send("03", 10000) }.getOrNull()
        if (reply == null || isError(reply)) null else parseFaultCodes(lines(reply))
    }

    suspend fun clearFaultCodes(): Boolean = withContext(Dispatchers.IO) {
        val reply = runCatching { send("04", 10000) }.getOrNull()
        reply != null && !isError(reply) && lines(reply).any { it.startsWith("44") }
    }

    private fun parseFaultCodes(lines: List<String>): List<String>? {
        val multiFrame = lines.filter { ':' in it }.joinToString("") { it.substringAfter(':') }
        val frames = if (multiFrame.isNotEmpty()) listOf(multiFrame) else lines
        val bodies = frames.filter { it.startsWith("43") && isHex(it) }.map { it.drop(2) }
        if (bodies.isEmpty()) return null
        return bodies.flatMap { body ->
            val hasCount = multiFrame.isNotEmpty() || body.length % 4 == 2
            val data = if (hasCount) body.drop(2) else body
            val limit = if (hasCount) body.take(2).toInt(16) else data.length / 4
            data.chunked(4).take(limit).filter { it.length == 4 && it != "0000" }.map { decode(it) }
        }.distinct()
    }

    private fun decode(hex: String): String {
        val first = hex.substring(0, 1).toInt(16)
        return "${"PCBU"[first shr 2]}${first and 3}${hex.substring(1)}"
    }
}
