package com.example.miditransposer

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var midiManager: MidiManager
    private lateinit var statusText: TextView
    private lateinit var deviceContainer: LinearLayout

    private val noteNames = arrayOf(
        "C", "#C", "D", "bE", "E", "F",
        "B", "bB", "A", "bA", "G", "#F"
    )
    private val noteSemitones = intArrayOf(
        0, 1, 2, 3, 4, 5,
        -1, -2, -3, -4, -5, 6
    )

    private var currentTranspose = 0
    private var useRpnMode = true
    private val noteButtons = mutableListOf<Button>()

    private data class OpenKeyboard(
        val name: String,
        val device: MidiDevice,
        val inputPort: MidiInputPort?,
        val outputPort: MidiOutputPort?
    )

    private val keyboards = mutableListOf<OpenKeyboard>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        midiManager = getSystemService(Context.MIDI_SERVICE) as MidiManager
        buildUi()
        scanDevices()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
            setBackgroundColor(Color.parseColor("#101820"))
        }

        val title = TextView(this).apply {
            text = "安卓移调器 · 美得理 SP-A500"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(title)

        statusText = TextView(this).apply {
            text = "请用 OTG 线连接琴的 USB-B 方口后点刷新"
            textSize = 14f
            setTextColor(Color.parseColor("#66CCFF"))
            setPadding(0, 16, 0, 16)
        }
        root.addView(statusText)

        val refreshBtn = Button(this).apply {
            text = "刷新并扫描 MIDI 设备"
            setOnClickListener { scanDevices() }
        }
        root.addView(refreshBtn)

        val modeSwitch = Switch(this).apply {
            text = "琴内移调模式 RPN（零延迟推荐）"
            setTextColor(Color.WHITE)
            isChecked = true
            setOnCheckedChangeListener { _, checked ->
                useRpnMode = checked
                applyTransposeToAll()
            }
        }
        root.addView(modeSwitch)

        val grid = GridLayout(this).apply {
            columnCount = 6
            rowCount = 2
            setPadding(0, 16, 0, 16)
        }

        noteNames.forEachIndexed { idx, name ->
            val btn = Button(this).apply {
                text = name
                textSize = 18f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1E3A5F"))
                setOnClickListener {
                    currentTranspose = noteSemitones[idx]
                    updateHighlight()
                    applyTransposeToAll()
                }
            }
            noteButtons.add(btn)
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = 110
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4, 4, 4, 4)
            }
            grid.addView(btn, lp)
        }
        root.addView(grid)

        val octaveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        octaveRow.addView(Button(this).apply {
            text = "-12"
            setOnClickListener {
                currentTranspose -= 12
                applyTransposeToAll()
            }
        })
        octaveRow.addView(Button(this).apply {
            text = "复位 C"
            setOnClickListener {
                currentTranspose = 0
                updateHighlight()
                applyTransposeToAll()
            }
        })
        octaveRow.addView(Button(this).apply {
            text = "+12"
            setOnClickListener {
                currentTranspose += 12
                applyTransposeToAll()
            }
        })
        root.addView(octaveRow)

        val devTitle = TextView(this).apply {
            text = "已连接设备（点击连接，多琴可联动）："
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 16, 0, 8)
        }
        root.addView(devTitle)

        deviceContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(deviceContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
        updateHighlight()
    }

    private fun updateHighlight() {
        noteButtons.forEachIndexed { i, btn ->
            btn.setBackgroundColor(
                if (noteSemitones[i] == currentTranspose)
                    Color.parseColor("#E53935")
                else
                    Color.parseColor("#1E3A5F")
            )
        }
    }

    private fun closeAllDevices() {
        keyboards.forEach {
            try {
                it.outputPort?.disconnect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {}
                })
                it.inputPort?.close()
                it.device.close()
            } catch (_: Exception) {}
        }
        keyboards.clear()
    }

    private fun scanDevices() {
        closeAllDevices()
        deviceContainer.removeAllViews()

        val devices = midiManager.devices
        if (devices.isEmpty()) {
            statusText.text = "未发现 MIDI 设备。请检查 OTG 线和琴是否开机"
            return
        }

        statusText.text = "发现 ${devices.size} 个 MIDI 设备"
        devices.forEach { info ->
            val devName = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI设备"
            val btn = Button(this).apply {
                text = "连接：$devName"
                setOnClickListener { openDevice(info) }
            }
            deviceContainer.addView(btn)
        }
    }

    private fun openDevice(info: MidiDeviceInfo) {
        midiManager.openDevice(info, { device ->
            if (device == null) {
                runOnUiThread { statusText.text = "打开设备失败（可能未授权 USB）" }
                return@openDevice
            }

            val devName = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI"
            val inputPort = device.openInputPort(0)
            val outputPort = device.openOutputPort(0)
            val kb = OpenKeyboard(devName, device, inputPort, outputPort)
            keyboards.add(kb)

            outputPort?.connect(object : MidiReceiver() {
                override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    if (useRpnMode) return
                    val shifted = transposeMidiMessages(msg, offset, count, currentTranspose)
                    keyboards.forEach { target ->
                        target.inputPort?.send(shifted, 0, shifted.size)
                    }
                }
            })

            runOnUiThread {
                statusText.text = "已连接：$devName，当前移调 $currentTranspose 半音"
                applyTransposeToAll()
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun applyTransposeToAll() {
        if (useRpnMode) {
            val data = buildRpnTransposeMessages(currentTranspose)
            keyboards.forEach { kb ->
                kb.inputPort?.send(data, 0, data.size)
            }
            statusText.text = "RPN 琴内移调已发送：$currentTranspose 半音"
        } else {
            statusText.text = "音符转发模式：$currentTranspose 半音（琴需开 Local Off）"
        }
    }

    private fun buildRpnTransposeMessages(semitones: Int): ByteArray {
        val clamped = semitones.coerceIn(-64, 63)
        val msb = (64 + clamped).coerceIn(0, 127)
        val list = mutableListOf<Byte>()
        for (ch in 0 until 16) {
            val base = 0xB0 or ch
            list += base.toByte(); list += 0x65.toByte(); list += 0x00.toByte()
            list += base.toByte(); list += 0x64.toByte(); list += 0x02.toByte()
            list += base.toByte(); list += 0x06.toByte(); list += msb.toByte()
            list += base.toByte(); list += 0x26.toByte(); list += 0x00.toByte()
            list += base.toByte(); list += 0x65.toByte(); list += 0x7F.toByte()
            list += base.toByte(); list += 0x64.toByte(); list += 0x7F.toByte()
        }
        return list.toByteArray()
    }

    private fun transposeMidiMessages(msg: ByteArray, offset: Int, count: Int, shift: Int): ByteArray {
        val out = msg.copyOfRange(offset, offset + count)
        var i = 0
        while (i < out.size) {
            val status = out[i].toInt() and 0xFF
            if (status < 0x80) { i++; continue }
            val type = status and 0xF0
            when (type) {
                0x80, 0x90, 0xA0, 0xB0, 0xE0 -> {
                    if (i + 2 < out.size) {
                        if (type == 0x80 || type == 0x90) {
                            val note = (out[i + 1].toInt() and 0xFF) + shift
                            out[i + 1] = note.coerceIn(0, 127).toByte()
                        }
                        i += 3
                    } else break
                }
                0xC0, 0xD0 -> i += 2
                else -> i++
            }
        }
        return out
    }
}
