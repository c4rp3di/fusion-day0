cmake_minimum_required(VERSION 3.18)
project(day0llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(FetchContent)

# llama.cpp se descarga en la compilación (el runner de GitHub Actions tiene red).
# Si una versión nueva rompe la API, fija aquí otra etiqueta que sepas que funciona.
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL           OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS    OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG        b5000
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(llama)

add_library(day0llama SHARED day0_llama.cpp)
find_library(log-lib log)
target_link_libraries(day0llama llama ${log-lib})
