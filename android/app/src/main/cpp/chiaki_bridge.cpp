#include <jni.h>
#include <chiaki/session.h>

extern "C" JNIEXPORT jstring JNICALL
Java_com_kamnder_mycyber_ps4_NativePs4Engine_nativeCoreStatus(JNIEnv *env, jobject /* thiz */)
{
    // This reports build linkage only. No PS4 discovery, pairing or commands are
    // exposed until the control-only stream patch and device tests are complete.
    return env->NewStringUTF("Chiaki protocol core linked; PS4 transport is not enabled yet.");
}
