// SPDX-License-Identifier: AGPL-3.0-only
// Chiaki discovery adapter for MY CYBER. Based on the pinned Momiji/Chiaki API.
#include <jni.h>
#include <chiaki/discovery.h>
#include <chiaki/log.h>
#include <chiaki/regist.h>
#include <cerrno>
#include <cstdlib>

#include <arpa/inet.h>
#include <netinet/in.h>
#include <unistd.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

namespace {
struct FoundConsole {
    std::string host;
    std::string name;
    std::string state;
    std::string systemVersion;
    std::string hostId;
    int target;
};
std::mutex foundMutex;
// Chiaki callback state is process-global; serialize complete discovery cycles so
// concurrent bridge instances cannot clear or mix one another's console results.
std::mutex discoveryCallMutex;
std::vector<FoundConsole> found;

std::string safe(const char *value) {
    return value ? std::string(value) : std::string();
}
std::string safeFixed(const char *value, size_t capacity) {
    if (!value) return {};
    const auto *end = static_cast<const char *>(std::memchr(value, '\0', capacity));
    return end ? std::string(value, end) : std::string(value, capacity);
}
void onDiscovered(ChiakiDiscoveryHost *host, void *) {
    if (!host || chiaki_discovery_host_is_ps5(host)) return; // MY CYBER currently supports PS4 only.
    FoundConsole item{safe(host->host_addr), safe(host->host_name),
        safe(chiaki_discovery_host_state_string(host->state)),
        safe(host->system_version), safe(host->host_id), static_cast<int>(chiaki_discovery_host_system_version_target(host))};
    if (item.host.empty()) return;
    std::lock_guard<std::mutex> lock(foundMutex);
    auto existing = std::find_if(found.begin(), found.end(), [&](const FoundConsole &v) {
        return v.host == item.host;
    });
    if (existing == found.end()) found.push_back(std::move(item));
    else *existing = std::move(item);
}
std::string jsonEscape(const std::string &value) {
    std::ostringstream out;
    for (unsigned char c : value) {
        switch (c) {
            case '"': out << "\\\""; break;
            case '\\': out << "\\\\"; break;
            case '\n': out << "\\n"; break;
            case '\r': out << "\\r"; break;
            case '\t': out << "\\t"; break;
            default: if (c >= 0x20) out << static_cast<char>(c);
        }
    }
    return out.str();
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_kamnder_mycyber_ps4_NativePs4Engine_nativeCoreStatus(JNIEnv *env, jobject) {
    return env->NewStringUTF("Chiaki protocol core linked; discovery adapter available.");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_kamnder_mycyber_ps4_NativePs4Engine_nativeDiscover(JNIEnv *env, jobject, jint timeoutMs) {
    std::lock_guard<std::mutex> discoveryLock(discoveryCallMutex);
    const int boundedTimeout = std::max(500, std::min(static_cast<int>(timeoutMs), 5000));
    {
        std::lock_guard<std::mutex> lock(foundMutex);
        found.clear();
    }

    ChiakiLog log;
    chiaki_log_init(&log, 0, nullptr, nullptr);
    ChiakiDiscovery discovery{};
    ChiakiErrorCode err = chiaki_discovery_init(&discovery, &log, AF_INET);
    if (err != CHIAKI_ERR_SUCCESS)
        return env->NewStringUTF("{\"ok\":false,\"error\":\"discovery_socket_failed\",\"consoles\":[]}");

    ChiakiDiscoveryThread listener{};
    err = chiaki_discovery_thread_start(&listener, &discovery, onDiscovered, nullptr);
    if (err != CHIAKI_ERR_SUCCESS) {
        chiaki_discovery_fini(&discovery);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"discovery_listener_failed\",\"consoles\":[]}");
    }

    ChiakiDiscoveryPacket packet{};
    packet.cmd = CHIAKI_DISCOVERY_CMD_SRCH;
    packet.protocol_version = CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS4;
    sockaddr_in broadcast{};
    broadcast.sin_family = AF_INET;
    broadcast.sin_port = htons(CHIAKI_DISCOVERY_PORT_PS4);
    broadcast.sin_addr.s_addr = htonl(INADDR_BROADCAST);
    err = chiaki_discovery_send(&discovery, &packet,
        reinterpret_cast<sockaddr *>(&broadcast), sizeof(broadcast));

    if (err == CHIAKI_ERR_SUCCESS) usleep(static_cast<useconds_t>(boundedTimeout) * 1000U);
    chiaki_discovery_thread_stop(&listener);
    chiaki_discovery_fini(&discovery);

    std::ostringstream json;
    json << "{\"ok\":" << (err == CHIAKI_ERR_SUCCESS ? "true" : "false")
         << ",\"error\":" << (err == CHIAKI_ERR_SUCCESS ? "null" : "\"discovery_send_failed\"")
         << ",\"consoles\":[";
    {
        std::lock_guard<std::mutex> lock(foundMutex);
        for (size_t i = 0; i < found.size(); ++i) {
            if (i) json << ",";
            const auto &v = found[i];
            json << "{\"host\":\"" << jsonEscape(v.host)
                 << "\",\"name\":\"" << jsonEscape(v.name)
                 << "\",\"state\":\"" << jsonEscape(v.state)
                 << "\",\"systemVersion\":\"" << jsonEscape(v.systemVersion)
                 << "\",\"hostId\":\"" << jsonEscape(v.hostId) << "\",\"target\":" << v.target << "}";
        }
    }
    json << "]}";
    return env->NewStringUTF(json.str().c_str());
}


namespace {
struct RegistrationWait {
    std::mutex mutex;
    std::condition_variable condition;
    bool finished = false;
    bool success = false;
    ChiakiRegisteredHost registered{};
};

void onRegistrationEvent(ChiakiRegistEvent *event, void *user) {
    if (!event || !user) return;
    auto *wait = static_cast<RegistrationWait *>(user);
    std::lock_guard<std::mutex> lock(wait->mutex);
    if (wait->finished) return;
    if (event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS && event->registered_host) {
        wait->registered = *event->registered_host;
        wait->success = true;
    }
    wait->finished = true;
    wait->condition.notify_all();
}

std::string bytesToHex(const uint8_t *bytes, size_t size) {
    static const char digits[] = "0123456789abcdef";
    std::string out;
    out.reserve(size * 2);
    for (size_t i = 0; i < size; ++i) {
        out.push_back(digits[(bytes[i] >> 4) & 0x0f]);
        out.push_back(digits[bytes[i] & 0x0f]);
    }
    return out;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_kamnder_mycyber_ps4_NativePs4Engine_nativePair(
    JNIEnv *env, jobject, jstring hostValue, jint target,
    jbyteArray accountIdValue, jstring pinValue) {
    if (!hostValue || !accountIdValue || !pinValue || env->GetArrayLength(accountIdValue) != CHIAKI_PSN_ACCOUNT_ID_SIZE) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"invalid_pairing_input\"}");
    }

    const char *hostChars = env->GetStringUTFChars(hostValue, nullptr);
    const char *pinChars = env->GetStringUTFChars(pinValue, nullptr);
    if (!hostChars || !pinChars) {
        if (hostChars) env->ReleaseStringUTFChars(hostValue, hostChars);
        if (pinChars) env->ReleaseStringUTFChars(pinValue, pinChars);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"jni_input_unavailable\"}");
    }

    std::string host(hostChars);
    std::string pin(pinChars);
    env->ReleaseStringUTFChars(hostValue, hostChars);
    env->ReleaseStringUTFChars(pinValue, pinChars);

    if (host.empty() || pin.size() != 8 ||
        !std::all_of(pin.begin(), pin.end(), [](unsigned char ch) { return ch >= '0' && ch <= '9'; })) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"invalid_pairing_input\"}");
    }

    uint32_t pinNumber = 0;
    for (char digit : pin) pinNumber = pinNumber * 10U + static_cast<uint32_t>(digit - '0');

    std::array<uint8_t, CHIAKI_PSN_ACCOUNT_ID_SIZE> accountId{};
    env->GetByteArrayRegion(accountIdValue, 0, static_cast<jsize>(accountId.size()),
        reinterpret_cast<jbyte *>(accountId.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return env->NewStringUTF("{\"ok\":false,\"error\":\"account_id_unavailable\"}");
    }

    ChiakiLog log;
    chiaki_log_init(&log, 0, nullptr, nullptr);
    ChiakiRegistInfo info{};
    info.target = static_cast<ChiakiTarget>(target);
    info.host = host.c_str();
    info.broadcast = true;
    info.psn_online_id = nullptr;
    std::memcpy(info.psn_account_id, accountId.data(), accountId.size());
    info.pin = pinNumber;
    info.console_pin = 0;
    info.holepunch_info = nullptr;

    RegistrationWait wait;
    ChiakiRegist regist{};
    ChiakiErrorCode startError = chiaki_regist_start(&regist, &log, &info, onRegistrationEvent, &wait);
    if (startError != CHIAKI_ERR_SUCCESS) {
        std::fill(accountId.begin(), accountId.end(), 0);
        std::fill(pin.begin(), pin.end(), '\0');
        return env->NewStringUTF("{\"ok\":false,\"error\":\"registration_start_failed\"}");
    }

    bool completed = false;
    {
        std::unique_lock<std::mutex> lock(wait.mutex);
        completed = wait.condition.wait_for(lock, std::chrono::seconds(20), [&wait] { return wait.finished; });
    }
    if (!completed) chiaki_regist_stop(&regist);
    chiaki_regist_fini(&regist);

    std::fill(accountId.begin(), accountId.end(), 0);
    std::fill(pin.begin(), pin.end(), '\0');

    if (!completed || !wait.success) {
        return env->NewStringUTF(completed
            ? "{\"ok\":false,\"error\":\"registration_failed\"}"
            : "{\"ok\":false,\"error\":\"registration_timeout\"}");
    }

    const auto &registered = wait.registered;
    std::ostringstream json;
    json << "{\"ok\":true,\"registrationKey\":\""
         << jsonEscape(safeFixed(registered.rp_regist_key, sizeof(registered.rp_regist_key)))
         << "\",\"registrationKeyType\":" << registered.rp_key_type
         << ",\"rpKey\":\""
         << bytesToHex(registered.rp_key, sizeof(registered.rp_key)) << "\",\"serverNickname\":\""
         << jsonEscape(safeFixed(registered.server_nickname, sizeof(registered.server_nickname))) << "\",\"serverMac\":\""
         << bytesToHex(registered.server_mac, sizeof(registered.server_mac)) << "\"}";
    return env->NewStringUTF(json.str().c_str());
}


extern "C" JNIEXPORT jstring JNICALL
Java_com_kamnder_mycyber_ps4_NativePs4Engine_nativeWake(
    JNIEnv *env, jobject, jstring hostValue, jstring registrationKeyValue) {
    if (!hostValue || !registrationKeyValue)
        return env->NewStringUTF("{\\"ok\\":false,\\"error\\":\\"invalid_wake_input\\"}");
    const char *hostChars = env->GetStringUTFChars(hostValue, nullptr);
    const char *keyChars = env->GetStringUTFChars(registrationKeyValue, nullptr);
    if (!hostChars || !keyChars) {
        if (hostChars) env->ReleaseStringUTFChars(hostValue, hostChars);
        if (keyChars) env->ReleaseStringUTFChars(registrationKeyValue, keyChars);
        return env->NewStringUTF("{\\"ok\\":false,\\"error\\":\\"jni_input_unavailable\\"}");
    }
    std::string host(hostChars), key(keyChars);
    env->ReleaseStringUTFChars(hostValue, hostChars);
    env->ReleaseStringUTFChars(registrationKeyValue, keyChars);
    const bool valid = !host.empty() && !key.empty() && key.size() <= 16 &&
        std::all_of(key.begin(), key.end(), [](unsigned char ch) {
            return (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') ||
                   (ch >= 'A' && ch <= 'F');
        });
    if (!valid) {
        std::fill(key.begin(), key.end(), '\\0');
        return env->NewStringUTF("{\\"ok\\":false,\\"error\\":\\"invalid_wake_credential\\"}");
    }
    errno = 0;
    char *end = nullptr;
    const unsigned long long credential = std::strtoull(key.c_str(), &end, 16);
    const bool parsed = errno == 0 && end == key.c_str() + key.size();
    std::fill(key.begin(), key.end(), '\\0');
    if (!parsed)
        return env->NewStringUTF("{\\"ok\\":false,\\"error\\":\\"wake_credential_parse_failed\\"}");
    ChiakiLog log;
    chiaki_log_init(&log, 0, nullptr, nullptr);
    const ChiakiErrorCode result = chiaki_discovery_wakeup(
        &log, nullptr, host.c_str(), static_cast<uint64_t>(credential), false);
    return env->NewStringUTF(result == CHIAKI_ERR_SUCCESS
        ? "{\\"ok\\":true}"
        : "{\\"ok\\":false,\\"error\\":\\"wake_send_failed\\"}");
}
