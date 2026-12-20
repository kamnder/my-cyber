cmake_minimum_required(VERSION 3.22.1)
project(mycyber_ps4_bridge LANGUAGES C CXX)

# The Chiaki source is pinned as a Git submodule. CI must check it out recursively.
set(CHIAKI_UPSTREAM_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../../third_party/momiji-chiaki-reference")
if(NOT EXISTS "${CHIAKI_UPSTREAM_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Pinned Chiaki source is missing. Initialize Git submodules recursively.")
endif()

# Build only the protocol core. Do not build Momiji's Android JNI/media layer.
set(CHIAKI_ENABLE_TESTS OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_ANDROID OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_RUDP ON CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_FFMPEG_DECODER OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_PI_DECODER OFF CACHE BOOL "" FORCE)
set(CHIAKI_LIB_ENABLE_OPUS OFF CACHE BOOL "" FORCE)
set(CHIAKI_LIB_ENABLE_MBEDTLS ON CACHE BOOL "" FORCE)
set(CHIAKI_LIB_MBEDTLS_EXTERNAL_PROJECT ON CACHE BOOL "" FORCE)
set(CHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_JERASURE OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_NANOPB OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_CURL OFF CACHE BOOL "" FORCE)

# Prevent unpinned configure-time downloads. These sources are pinned submodules.
set(FETCHCONTENT_FULLY_DISCONNECTED ON CACHE BOOL "" FORCE)
set(FETCHCONTENT_SOURCE_DIR_MBEDTLS "${CHIAKI_UPSTREAM_DIR}/third-party/mbedtls" CACHE PATH "" FORCE)
set(FETCHCONTENT_SOURCE_DIR_JSON-C "${CHIAKI_UPSTREAM_DIR}/third-party/json-c" CACHE PATH "" FORCE)
set(FETCHCONTENT_SOURCE_DIR_MINIUPNPC "${CHIAKI_UPSTREAM_DIR}/third-party/miniupnp" CACHE PATH "" FORCE)


# Apply the narrowly scoped MY CYBER control-only patch to the exact pinned
# Chiaki submodule. Make configuration idempotent when CMake regenerates.
find_package(Git REQUIRED)
set(CHIAKI_CONTROL_ONLY_PATCH "${CMAKE_CURRENT_LIST_DIR}/../../../../../patches/chiaki-control-only.patch")
execute_process(
    COMMAND ${GIT_EXECUTABLE} -C "${CHIAKI_UPSTREAM_DIR}" apply --unidiff-zero --reverse --check "${CHIAKI_CONTROL_ONLY_PATCH}"
    RESULT_VARIABLE CHIAKI_PATCH_ALREADY_APPLIED
    OUTPUT_QUIET ERROR_QUIET
)
if(NOT CHIAKI_PATCH_ALREADY_APPLIED EQUAL 0)
    execute_process(
        COMMAND ${GIT_EXECUTABLE} -C "${CHIAKI_UPSTREAM_DIR}" apply --unidiff-zero --check "${CHIAKI_CONTROL_ONLY_PATCH}"
        RESULT_VARIABLE CHIAKI_PATCH_CHECK
        OUTPUT_VARIABLE CHIAKI_PATCH_CHECK_OUT
        ERROR_VARIABLE CHIAKI_PATCH_CHECK_ERR
    )
    if(NOT CHIAKI_PATCH_CHECK EQUAL 0)
        message(FATAL_ERROR "MY CYBER Chiaki control-only patch does not match the pinned upstream source: ${CHIAKI_PATCH_CHECK_OUT}${CHIAKI_PATCH_CHECK_ERR}")
    endif()
    execute_process(
        COMMAND ${GIT_EXECUTABLE} -C "${CHIAKI_UPSTREAM_DIR}" apply --unidiff-zero "${CHIAKI_CONTROL_ONLY_PATCH}"
        RESULT_VARIABLE CHIAKI_PATCH_APPLY
        OUTPUT_VARIABLE CHIAKI_PATCH_APPLY_OUT
        ERROR_VARIABLE CHIAKI_PATCH_APPLY_ERR
    )
    if(NOT CHIAKI_PATCH_APPLY EQUAL 0)
        message(FATAL_ERROR "Failed to apply MY CYBER Chiaki control-only patch: ${CHIAKI_PATCH_APPLY_OUT}${CHIAKI_PATCH_APPLY_ERR}")
    endif()
endif()

add_subdirectory("${CHIAKI_UPSTREAM_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/chiaki-core")

add_library(mycyber-ps4 SHARED chiaki_bridge.cpp)
target_compile_features(mycyber-ps4 PRIVATE cxx_std_17)
target_link_libraries(mycyber-ps4 PRIVATE chiaki-lib)

find_library(ANDROID_LOG_LIB log REQUIRED)
find_library(ANDROID_LIB android REQUIRED)
target_link_libraries(mycyber-ps4 PRIVATE ${ANDROID_LOG_LIB} ${ANDROID_LIB})
