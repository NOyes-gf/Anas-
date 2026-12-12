package com.example

import android.content.Context
import com.example.bluetooth.BluetoothChatManager
import com.example.data.local.NearChatDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.media.MediaStorageManager
import com.example.data.repository.ChatRepository

class AppContainer(context: Context) {
    private val database = NearChatDatabase.getInstance(context)
    private val mediaStorage = MediaStorageManager(context)
    private val preferencesRepository = UserPreferencesRepository(context)
    private val bluetoothManager = BluetoothChatManager(
        context = context.applicationContext,
        chatDao = database.chatDao(),
        mediaStorage = mediaStorage,
        prefsRepo = preferencesRepository
    )

    val chatRepository = ChatRepository(
        chatDao = database.chatDao(),
        bluetoothManager = bluetoothManager,
        mediaStorage = mediaStorage,
        prefsRepository = preferencesRepository
    )
}
