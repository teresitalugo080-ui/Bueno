package com.ejemplo.controlbt

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Hace que este celular se presente por Bluetooth como un control (perfil HID). */
@SuppressLint("MissingPermission") // MainActivity pide los permisos antes de usar esta clase
class HidGamepad(private val context: Context, private val onStatus: (String) -> Unit) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null   // el celular que recibe
    @Volatile private var registered = false              // ¿Android nos aceptó como control?
    @Volatile private var registering = false
    private var requested = false
    private var listening = false
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var lastReport = byteArrayOf(0, 0, 8, 0, 0, 0, 0)   // todo suelto

    /*
     * El "descriptor HID" es el manual que se le entrega al otro equipo:
     * le dice qué somos (un gamepad) y qué significa cada byte que enviaremos.
     */
    private val descriptor = intArrayOf(
        0x05, 0x01,        // Página: controles genéricos
        0x09, 0x05,        // Somos un: Game Pad
        0xA1, 0x01,        // Inicio de la colección
        0x85, 0x01,        //   Reporte número 1
        // Bytes 0 y 1: 16 botones, un bit cada uno
        0x05, 0x09,
        0x19, 0x01, 0x29, 0x10,
        0x15, 0x00, 0x25, 0x01,
        0x75, 0x01, 0x95, 0x10,
        0x81, 0x02,
        // Byte 2: cruceta (0 = arriba, en sentido del reloj; 8 = suelta)
        0x05, 0x01, 0x09, 0x39,
        0x15, 0x00, 0x25, 0x07,
        0x35, 0x00, 0x46, 0x3B, 0x01, 0x65, 0x14,
        0x75, 0x04, 0x95, 0x01, 0x81, 0x42,
        0x65, 0x00, 0x45, 0x00,
        0x75, 0x04, 0x95, 0x01, 0x81, 0x03,   // 4 bits de relleno
        // Bytes 3 a 6: joystick izquierdo (X, Y) y derecho (Z, Rz)
        0x09, 0x30, 0x09, 0x31, 0x09, 0x32, 0x09, 0x35,
        0x15, 0x81, 0x25, 0x7F,               // de -127 a 127
        0x75, 0x08, 0x95, 0x04, 0x81, 0x02,
        0xC0               // Fin de la colección
    ).map { it.toByte() }.toByteArray()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
            registered = isRegistered
            registering = false
            if (isRegistered) {
                onStatus("Registrado como control. Ya puedes emparejar")
                pluggedDevice?.let { d -> main.post { connect(d) } }
            } else {
                host = null
                onStatus("Se perdió el registro (la app salió de pantalla)")
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> { host = device; onStatus("CONECTADO a ${device.name}") }
                BluetoothProfile.STATE_CONNECTING -> onStatus("Conectando con ${device.name}…")
                BluetoothProfile.STATE_DISCONNECTED -> {
                    host = null
                    onStatus("Sin conexión con ${device.name}")
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(device, type, id, lastReport)
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    // Al terminar un emparejamiento, intentamos conectar sin que haya que tocar nada
    private val pairing = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
            if (state != BluetoothDevice.BOND_BONDED) return
            @Suppress("DEPRECATION")
            val device: BluetoothDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) ?: return
            onStatus("Emparejado con ${device.name}")
            main.postDelayed({ connect(device) }, 1500)
        }
    }

    private fun listenForPairing() {
        if (listening) return
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(pairing, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(pairing, filter)
        listening = true
    }

    /** Se puede llamar muchas veces: solo hace lo que falte. */
    fun start() {
        val bt = adapter
        if (bt == null || !bt.isEnabled) { onStatus("El Bluetooth está apagado"); return }
        listenForPairing()
        if (hid != null) { register(); return }
        if (requested) return

        requested = bt.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                register()
            }
            override fun onServiceDisconnected(profile: Int) {
                hid = null; host = null
                requested = false; registered = false; registering = false
            }
        }, BluetoothProfile.HID_DEVICE)

        if (!requested) onStatus("ERROR: este celular no permite funcionar como control")
        else main.postDelayed({
            if (hid == null) onStatus("ERROR: el perfil HID no respondió (puede estar desactivado por el fabricante)")
        }, 5000)
    }

    private fun register() {
        val device = hid ?: return
        if (registered || registering) return
        registering = true
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Control BT", "Control de videojuegos", "Ejemplo",
            BluetoothHidDevice.SUBCLASS2_GAMEPAD, descriptor
        )
        if (!device.registerApp(sdp, null, null, executor, callback)) {
            registering = false
            onStatus("ERROR: registro rechazado. Cierra otras apps de control y reinicia el Bluetooth")
        }
    }

    /** Conectar con un equipo ya emparejado. */
    fun connect(device: BluetoothDevice) {
        if (!registered) { onStatus("Todavía no está registrado como control"); return }
        if (host == device) return
        onStatus("Intentando conectar con ${device.name}")
        if (hid?.connect(device) != true) onStatus("Android rechazó el intento de conexión")
    }

    fun log(text: String) = onStatus(text)

    fun pairedDevices(): List<BluetoothDevice> = adapter?.bondedDevices?.toList() ?: emptyList()

    /** Envía el estado completo del control: 7 bytes. */
    fun send(buttons: Int, hat: Int, lx: Int, ly: Int, rx: Int, ry: Int) {
        fun axis(v: Int) = v.coerceIn(-127, 127).toByte()
        lastReport = byteArrayOf(
            (buttons and 0xFF).toByte(), ((buttons shr 8) and 0xFF).toByte(),
            hat.coerceIn(0, 8).toByte(),
            axis(lx), axis(ly), axis(rx), axis(ry)
        )
        host?.let { hid?.sendReport(it, 1, lastReport) }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        if (listening) { context.unregisterReceiver(pairing); listening = false }
        hid?.let { d ->
            host?.let { d.disconnect(it) }
            d.unregisterApp()
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, d)
        }
        hid = null
        host = null
    }
}
