package com.rokid.dialmenu

import android.content.Context
import com.google.gson.Gson
import java.io.InputStreamReader

object MenuConfig {
    fun load(context: Context): List<MenuItem> {
        return try {
            val inputStream = context.assets.open("menu_config.json")
            val reader = InputStreamReader(inputStream)
            val items = Gson().fromJson(reader, Array<MenuItem>::class.java).toList()
            reader.close()
            items
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }
}
