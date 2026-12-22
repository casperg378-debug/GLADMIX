cmake_minimum_required(VERSION 3.22.1)
project(gladmix_dsp LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(gladmix_dsp SHARED native_dsp.cpp)

target_compile_options(gladmix_dsp PRIVATE
    -O3
    -ffast-math
    -fno-finite-math-only
    -fno-exceptions
    -fno-rtti
)

find_library(log-lib log)
find_library(aaudio-lib aaudio)
target_link_libraries(gladmix_dsp ${log-lib} ${aaudio-lib})
