package com.batteryswitch.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.accountDataStore by preferencesDataStore(name = "account")

/**
 * 云端账号登录态。token 存在 DataStore（应用私有目录），
 * 未登录时 App 仍可完整使用蓝牙/局域网本地模式。
 */
class AccountStore(private val context: Context) {

    private val tokenKey = stringPreferencesKey("jwt_token")
    private val emailKey = stringPreferencesKey("email")

    val token: Flow<String?> = context.accountDataStore.data.map { it[tokenKey] }
    val email: Flow<String?> = context.accountDataStore.data.map { it[emailKey] }

    suspend fun saveLogin(email: String, token: String) {
        context.accountDataStore.edit {
            it[emailKey] = email
            it[tokenKey] = token
        }
    }

    suspend fun logout() {
        context.accountDataStore.edit {
            it.remove(tokenKey)
            it.remove(emailKey)
        }
    }
}
