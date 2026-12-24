cmake_minimum_required(VERSION 3.22)
project(localintent_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)

# llama.cpp is pinned to a tag whose API is stable (llama_decode not deprecated). Do not float this.
set(LLAMA_CPP_TAG "b6000" CACHE STRING "llama.cpp git tag")

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)

include(FetchContent)
FetchContent_Declare(llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG ${LLAMA_CPP_TAG}
    GIT_SHALLOW TRUE)
FetchContent_MakeAvailable(llama)

add_library(localintent_llama SHARED llama_bridge.cpp)
target_link_libraries(localintent_llama PRIVATE llama android log)
target_compile_options(localintent_llama PRIVATE -fexceptions)
