package com.inventory.scannerkeyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * Nơi lưu [UserModel] trong bộ nhớ riêng của ứng dụng (filesDir, không sao lưu lên đám mây vì allowBackup = false).
 * Dùng chung một đối tượng cho bàn phím và màn hình cài đặt (cùng tiến trình). Ghi file ở luồng nền, gộp nhiều lần
 * thay đổi liên tiếp thành một lần ghi, và ghi qua file tạm rồi đổi tên để không hỏng dữ liệu nếu bị ngắt giữa chừng.
 */
object UserDataStore {
    private const val FILE = "user_model.txt"
    @Volatile private var model: UserModel? = null
    @Volatile private var file: File? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "userdata-io").also { it.isDaemon = true } }
    private val handler = Handler(Looper.getMainLooper())
    private val saveRunnable = Runnable { saveNow() }

    /** Nạp (nếu chưa) và trả về mô hình; đọc file nhỏ nên nhanh, nhưng bàn phím gọi ở luồng nền. */
    @Synchronized fun get(context: Context): UserModel {
        model?.let { return it }
        val f = File(context.applicationContext.filesDir, FILE)
        file = f
        val m = try {
            if (f.exists()) UserModel.parse(f.readText(Charsets.UTF_8)) else UserModel()
        } catch (_: Throwable) { UserModel() }
        model = m
        return m
    }

    fun loadAsync(context: Context, onDone: (UserModel) -> Unit) {
        val app = context.applicationContext
        val t = Thread { onDone(get(app)) }
        t.name = "userdata-loader"; t.isDaemon = true; t.priority = Thread.MIN_PRIORITY
        t.start()
    }

    /** Hẹn ghi sau vài giây (gộp các thay đổi liên tiếp). */
    fun scheduleSave() {
        handler.removeCallbacks(saveRunnable)
        handler.postDelayed(saveRunnable, 3000L)
    }

    fun saveNow() {
        handler.removeCallbacks(saveRunnable)
        val m = model ?: return
        val f = file ?: return
        val text = m.serialize()
        io.execute {
            try {
                val tmp = File(f.parentFile, "$FILE.tmp")
                tmp.writeText(text, Charsets.UTF_8)
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            } catch (_: Throwable) { }
        }
    }

    /** Xóa toàn bộ dữ liệu đã học (từ điển cá nhân, thói quen, từ đã hoàn tác). */
    fun deleteAll(context: Context) {
        get(context).clear()
        saveNow()
    }
}
