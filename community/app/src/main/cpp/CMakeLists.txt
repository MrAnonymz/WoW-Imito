cmake_minimum_required(VERSION 3.22.1)
add_compile_options("-ffile-prefix-map=${CMAKE_SOURCE_DIR}=src" "-fmacro-prefix-map=${CMAKE_SOURCE_DIR}=src" "-ffile-prefix-map=${ANDROID_NDK}=ndk" "-fmacro-prefix-map=${ANDROID_NDK}=ndk")

option(WRATHRT_DIAGNOSTICS "Enable bounded local USB diagnostics" OFF)
if(WRATHRT_DIAGNOSTICS)
    add_compile_definitions(WRATHRT_DIAGNOSTICS=1)
else()
    add_compile_definitions(WRATHRT_DIAGNOSTICS=0)
endif()

# Align locally rebuilt JNI libraries for modern Android page sizes.
# Bundled upstream prebuilts still require Android's compatibility handling.
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384")

add_subdirectory(winlator)
add_subdirectory(vortekrenderer)
add_subdirectory(virglrenderer)
# This dedicated WoW build plays streamed game audio through Android AudioTrack.
# The desktop MIDI synthesizer is intentionally not part of the Android runtime.
add_subdirectory(libadrenotools)
add_subdirectory(gladiorenderer)

add_library(imito_winepaths SHARED winepaths.c)
target_link_libraries(imito_winepaths dl)

add_library(imito_forever_bcn SHARED forever_bcn.c)
target_compile_options(imito_forever_bcn PRIVATE -fvisibility=hidden)
target_link_libraries(imito_forever_bcn dl)

add_library(imito_forever_panvk_guard SHARED forever_panvk_guard.c)
target_include_directories(imito_forever_panvk_guard PRIVATE "${ANDROID_NDK}/sources/third_party/vulkan/src/include")
target_compile_options(imito_forever_panvk_guard PRIVATE -fvisibility=hidden)
