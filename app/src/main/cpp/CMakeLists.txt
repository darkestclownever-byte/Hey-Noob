# Hey! Noob native game engine
# Modular, header-driven C core with a small C++ JNI surface.

cmake_minimum_required(VERSION 3.22.1)
project(heynoob LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# POSIX features (clock_gettime, strnlen) across all translation units.
add_compile_definitions(_POSIX_C_SOURCE=200809L)

# Hardening / optimization
set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG -fvisibility=hidden -ffunction-sections -fdata-sections")
set(CMAKE_SHARED_LINKER_FLAGS_RELEASE "-Wl,--gc-sections -Wl,-z,relro -Wl,-z,now")

# Modular sources grouped by concern
set(HEYNOOB_CORE_SOURCES
    src/hn_log.c
    src/hn_math.c
    src/hn_alloc.c
    src/hn_str.c
    src/hn_hash.c
    src/hn_input.c
    src/hn_camera.c
)

set(HEYNOOB_GAMEPLAY_SOURCES
    src/hn_level.c
    src/hn_entity.c
    src/hn_physics.c
    src/hn_collision.c
    src/hn_trap.c
    src/hn_enemy.c
    src/hn_logic.c
    src/hn_validate.c
    src/hn_checkpoint.c
    src/hn_player.c
    src/hn_game.c
    src/hn_timer.c
    src/hn_render.c
)

set(HEYNOOB_PERSIST_SOURCES
    src/hn_save.c
    src/hn_save_format.c
    src/hn_achievements.c
    src/hn_stats.c
)

set(HEYNOOB_PLATFORM_SOURCES
    src/hn_jni.c
    src/hn_platform_android.c
)

add_library(heynoob SHARED
    ${HEYNOOB_CORE_SOURCES}
    ${HEYNOOB_GAMEPLAY_SOURCES}
    ${HEYNOOB_PERSIST_SOURCES}
    ${HEYNOOB_PLATFORM_SOURCES}
)

target_include_directories(heynoob PUBLIC include)

# 16 KB memory page-size support (mandatory for Google Play, targetSdk 35+).
# Ensures LOAD segments are 16 KB aligned regardless of NDK default.
target_link_options(heynoob PRIVATE "-Wl,-z,max-page-size=16384")

target_link_libraries(heynoob
    log
    android
)

# Strip symbols in release
set_target_properties(heynoob PROPERTIES
    LINK_FLAGS_RELEASE "-s"
)

# Disable exceptions in C++ side; engine is C.
target_compile_options(heynoob PRIVATE -Wno-unused-parameter)