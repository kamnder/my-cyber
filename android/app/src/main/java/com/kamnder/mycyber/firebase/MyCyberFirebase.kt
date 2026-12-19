package com.kamnder.mycyber.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Uses the same public Firebase project configuration as the MY CYBER web client.
 * Authentication remains user-scoped; no Admin SDK credentials or PS4 secrets are embedded.
 */
object MyCyberFirebase {
    private const val API_KEY = "AIzaSyDHBNhZwJI9MjYgJYA0yav0vVODFfVXYuM"
    private const val APPLICATION_ID = "1:360174504488:web:c1a27d04e979c93bdec31d"
    private const val PROJECT_ID = "my-cyber-614bf"
    private const val STORAGE_BUCKET = "my-cyber-614bf.firebasestorage.app"

    fun initialize(context: Context): FirebaseApp {
        return FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?: FirebaseApp.initializeApp(
                context.applicationContext,
                FirebaseOptions.Builder()
                    .setApiKey(API_KEY)
                    .setApplicationId(APPLICATION_ID)
                    .setProjectId(PROJECT_ID)
                    .setStorageBucket(STORAGE_BUCKET)
                    .build()
            )
    }

    fun auth(context: Context): FirebaseAuth = FirebaseAuth.getInstance(initialize(context))

    fun firestore(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(initialize(context))
}
