// SPDX-License-Identifier: AGPL-3.0-only
// Chiaki discovery adapter for MY CYBER. Based on the pinned Momiji/Chiaki API.
#include <jni.h>
#include <chiaki/discovery.h>
#include <chiaki/log.h>

#include <arpa/inet.h>
#include <netinet/in.h>
#include <unistd.h>

#include <algorithm>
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
