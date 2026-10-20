package com.programminghut.ann.utils

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.programminghut.ann.models.SavedHome

class HomeMapRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ann_home_maps_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        private const val KEY_HOMES_LIST = "key_saved_homes_list"
    }

    fun getAllSavedHomes(): List<SavedHome> {
        val json = prefs.getString(KEY_HOMES_LIST, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedHome>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getHomeById(homeId: String): SavedHome? {
        return getAllSavedHomes().firstOrNull { it.id == homeId }
    }

    fun saveHome(home: SavedHome) {
        val currentHomes = getAllSavedHomes().toMutableList()
        val existingIndex = currentHomes.indexOfFirst { it.id == home.id }
        if (existingIndex != -1) {
            currentHomes[existingIndex] = home
        } else {
            currentHomes.add(home)
        }
        val json = gson.toJson(currentHomes)
        prefs.edit().putString(KEY_HOMES_LIST, json).apply()
    }

    fun deleteHome(homeId: String) {
        val currentHomes = getAllSavedHomes().toMutableList()
        currentHomes.removeAll { it.id == homeId }
        val json = gson.toJson(currentHomes)
        prefs.edit().putString(KEY_HOMES_LIST, json).apply()
    }
}
