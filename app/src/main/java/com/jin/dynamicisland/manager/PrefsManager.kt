package com.jin.dynamicisland.manager

import android.content.Context
import android.content.SharedPreferences

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("dynamic_island_prefs", Context.MODE_PRIVATE)

    var offsetY: Int
        get() = prefs.getInt("offset_y", 12)
        set(value) = prefs.edit().putInt("offset_y", value).apply()

    var petEnabled: Boolean
        get() = prefs.getBoolean("pet_enabled", true)
        set(value) = prefs.edit().putBoolean("pet_enabled", value).apply()

    var petIndex: Int
        get() = prefs.getInt("pet_index", 0)
        set(value) = prefs.edit().putInt("pet_index", value).apply()

    fun currentPetEmoji(): String {
        val pets = listOf("🐱", "🌱", "👾", "🦊", "🐧")
        return pets[petIndex % pets.size]
    }

    fun cyclePet(): String {
        petIndex = (petIndex + 1) % 5
        return currentPetEmoji()
    }
}
