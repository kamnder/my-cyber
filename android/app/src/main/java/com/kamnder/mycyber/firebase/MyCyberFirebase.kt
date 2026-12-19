package com.kamnder.mycyber.firebase

import android.content.Context
import com.kamnder.mycyber.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Uses the same public Firebase project configuration as the MY CYBER web client.
 * Authentication remains user-scoped; no Admin SDK credentials or PS4 secrets are embedded.
 */
object MyCyberFirebase {
    private const val API_KEY = "AIzaSyDHBNhZwJI9MjYgJYA0yav0vVODFfVXYuM"
    private const val PROJECT_ID = "my-cyber-614bf"
    private const val STORAGE_BUCKET = "my-cyber-614bf.firebasestorage.app"

    fun initialize(context: Context): FirebaseApp {
        return FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?: run {
                require(BuildConfig.FIREBASE_ANDROID_APP_ID.startsWith("1:") && BuildConfig.FIREBASE_ANDROID_APP_ID.contains(":android:")) {
                    "Register the MY CYBER Android app in Firebase and set FIREBASE_ANDROID_APP_ID."
                }
                FirebaseApp.initializeApp(
                context.applicationContext,
                FirebaseOptions.Builder()
                    .setApiKey(API_KEY)
                    .setApplicationId(BuildConfig.FIREBASE_ANDROID_APP_ID)
                    .setProjectId(PROJECT_ID)
                    .setStorageBucket(STORAGE_BUCKET)
                    .build()
                )
            }
    }

    fun auth(context: Context): FirebaseAuth = FirebaseAuth.getInstance(initialize(context))

    fun firestore(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(initialize(context))

    /** Native agent sign-in uses the shop member account; passwords are never persisted here. */
    fun signIn(context: Context, email: String, password: String): Task<AuthResult> {
        require(email.isNotBlank() && password.isNotEmpty()) { "Email and password are required." }
        return auth(context).signInWithEmailAndPassword(email.trim(), password)
    }

    fun signOut(context: Context) {
        auth(context).signOut()
    }
}
