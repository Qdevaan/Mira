cmake_minimum_required(VERSION 3.22.1)
project(mira C CXX)

# Android's newer phones have larger pages of memory
add_link_options(-Wl,-z,max-page-size=16384)

add_library(light SHARED light.c)
target_link_libraries(light android dl)

# Writes down what is said: whisper.cpp (MIT licence), built here from its own source. The checksum sees to it that it is always the same
include(FetchContent)
set(BUILD_SHARED_LIBS OFF)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
if (ANDROID_ABI STREQUAL "arm64-v8a")
  # What phones since about 2018 can do. Older ones would take longer than the film, so the app doesn't offer it there: see Ears.kt
  set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
else()
  # Only for the emulated phone, whose chip can do less than the computer it runs on
  foreach (feature AVX AVX2 BMI2 FMA F16C)
    set(GGML_${feature} OFF CACHE BOOL "" FORCE)
  endforeach()
endif()
# Speed matters here, also in a version for finding mistakes
add_compile_options(-O3 -ffunction-sections -fdata-sections)
FetchContent_Declare(whisper
  URL https://github.com/ggml-org/whisper.cpp/archive/96ec4d9823e9d0211944172da35f9f29134af990.tar.gz
  URL_HASH SHA256=4d46e659151f31535b3947e322a58b0c604d3cbe93dfb284294e989a19d25ad7)
FetchContent_GetProperties(whisper)
if (NOT whisper_POPULATED)
  FetchContent_Populate(whisper)
  add_subdirectory(${whisper_SOURCE_DIR} ${whisper_BINARY_DIR} EXCLUDE_FROM_ALL)
endif()

add_library(ears SHARED ears.cpp)
target_compile_features(ears PRIVATE cxx_std_17)
target_link_libraries(ears whisper log)
target_link_options(ears PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
