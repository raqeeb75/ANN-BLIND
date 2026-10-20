package com.programminghut.ann.utils

import android.content.Context
import android.content.SharedPreferences
import com.programminghut.ann.models.UserRole

class UserRoleManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ann_user_role_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SELECTED_ROLE = "key_selected_role"
        private const val KEY_HAS_SELECTED_ROLE = "key_has_selected_role"
    }

    fun hasSelectedRole(): Boolean {
        return prefs.getBoolean(KEY_HAS_SELECTED_ROLE, false)
    }

    fun getSavedRole(): String {
        return prefs.getString(KEY_SELECTED_ROLE, UserRole.BLIND_USER) ?: UserRole.BLIND_USER
    }

    fun saveRole(role: String) {
        prefs.edit()
            .putString(KEY_SELECTED_ROLE, role)
            .putBoolean(KEY_HAS_SELECTED_ROLE, true)
            .apply()
    }

    fun clearRole() {
        prefs.edit()
            .remove(KEY_SELECTED_ROLE)
            .putBoolean(KEY_HAS_SELECTED_ROLE, false)
            .apply()
    }
}
