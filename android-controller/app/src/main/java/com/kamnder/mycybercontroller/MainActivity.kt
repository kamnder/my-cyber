package com.kamnder.mycybercontroller

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : AppCompatActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private lateinit var status: TextView
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var connectButton: Button
    private var enrolledShopId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
        auth.currentUser?.let { enrollForSingleShop(it.uid) }
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 36, 36, 36)
        }
        val title = TextView(this).apply {
            text = "MY CYBER Controller Hub"
            textSize = 23f
            gravity = Gravity.CENTER
        }
        val hint = TextView(this).apply {
            text = "سجّل الدخول بحساب MY CYBER الخاص بالمحل لربط هذا التابلت."
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }
        email = EditText(this).apply {
            hint = "البريد الإلكتروني"
            inputType = 33
        }
        password = EditText(this).apply {
            hint = "كلمة المرور"
            inputType = 129
        }
        connectButton = Button(this).apply {
            text = "تسجيل الدخول وربط التابلت"
            setOnClickListener { signInAndEnroll() }
        }
        status = TextView(this).apply {
            text = "غير مرتبط"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }
        root.addView(title)
        root.addView(hint)
        root.addView(email, matchWidth())
        root.addView(password, matchWidth())
        root.addView(connectButton, matchWidth())
        root.addView(status, matchWidth())
        setContentView(root)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = 10 }

    private fun signInAndEnroll() {
        val address = email.text.toString().trim()
        val secret = password.text.toString()
        if (address.isBlank() || secret.isBlank()) {
            status.text = "أدخل البريد الإلكتروني وكلمة المرور."
            return
        }
        setBusy(true, "جارٍ تسجيل الدخول...")
        auth.signInWithEmailAndPassword(address, secret)
            .addOnSuccessListener { result -> enrollForSingleShop(result.user?.uid ?: return@addOnSuccessListener) }
            .addOnFailureListener { error ->
                setBusy(false, "تعذر تسجيل الدخول: ${error.localizedMessage ?: "تحقق من البيانات والاتصال"}")
            }
    }

    private fun enrollForSingleShop(uid: String) {
        setBusy(true, "جارٍ العثور على محل الحساب...")
        db.collection("users").document(uid).collection("shopMemberships").get()
            .addOnSuccessListener { memberships ->
                if (memberships.isEmpty) {
                    setBusy(false, "هذا الحساب غير مرتبط بمحل في MY CYBER.")
                    return@addOnSuccessListener
                }
                if (memberships.size() != 1) {
                    setBusy(false, "الحساب مرتبط بأكثر من محل. يلزم اختيار المحل من لوحة MY CYBER أولاً.")
                    return@addOnSuccessListener
                }
                val shopId = memberships.documents.first().id
                val controllerRef = db.collection("shops").document(shopId)
                    .collection("controllers").document(uid)
                val data = mapOf(
                    "userId" to uid,
                    "shopId" to shopId,
                    "platform" to "android",
                    "appVersion" to BuildConfig.VERSION_NAME,
                    "status" to "online",
                    "capabilities" to listOf("heartbeat", "smart_tv_inventory"),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                controllerRef.set(data)
                    .addOnSuccessListener {
                        enrolledShopId = shopId
                        setBusy(false, "تم ربط التابلت بالمحل. التحكم بالشاشات لم يُفعّل بعد.")
                    }
                    .addOnFailureListener { error ->
                        setBusy(false, "تعذر حفظ الربط: ${error.localizedMessage ?: "تحقق من صلاحيات Firestore"}")
                    }
            }
            .addOnFailureListener { error ->
                setBusy(false, "تعذر قراءة المحلات: ${error.localizedMessage ?: "تحقق من الصلاحيات"}")
            }
    }

    override fun onResume() {
        super.onResume()
        val shopId = enrolledShopId ?: return
        val uid = auth.currentUser?.uid ?: return
        db.collection("shops").document(shopId).collection("controllers").document(uid)
            .update("lastSeenAt", FieldValue.serverTimestamp(), "status", "online")
    }

    private fun setBusy(busy: Boolean, message: String) {
        connectButton.isEnabled = !busy
        status.text = message
    }
}
