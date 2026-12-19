package app.chobkhat.data.local

import android.content.Context
import androidx.room.Room

object DatabaseProvider {
    @Volatile
    private var instance: ChobKhatDatabase? = null

    fun get(context: Context): ChobKhatDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ChobKhatDatabase::class.java,
                "chobkhat.db"
            ).build().also { instance = it }
        }
}
