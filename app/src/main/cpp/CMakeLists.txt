cmake_minimum_required(VERSION 3.22.1)
project("imagecapturefromcamera")

# 1. FORCE 16KB ALIGNMENT (Fixes Android 15 compatibility)
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

# 2. Use your physical jniLibs folder (Absolute Path via CMAKE_SOURCE_DIR)
# This points to: app/src/main/jniLibs/arm64-v8a
set(jni_lib_dir "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")

# 3. Add headers
include_directories("${CMAKE_SOURCE_DIR}/include")

add_library(imagecapturefromcamera SHARED native-lib.cpp)

# 4. Linker Workarounds
target_link_options(imagecapturefromcamera PRIVATE
    "LINKER:-z,muldefs"
    "LINKER:--allow-shlib-undefined"
    "LINKER:--no-fatal-warnings"
)

# 5. Direct Link to the files you showed in your screenshot
target_link_libraries(
    imagecapturefromcamera
    "${jni_lib_dir}/libpytorch_jni_lite.so"
    "${jni_lib_dir}/libfbjni.so"
    log
)