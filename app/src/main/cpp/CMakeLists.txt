cmake_minimum_required(VERSION 3.22.1)

project(offka_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ---------------------------------------------------------------------------
# Stage 1: placeholder native library so the Gradle <-> CMake pipeline works.
# Stage 2 links the real Alibaba MNN-LLM binaries produced by llmexport.py:
#   libMNN.so, libllm.so (and their deps) are expected in cpp/mnn/<abi>/.
# ---------------------------------------------------------------------------

set(OFFKA_MNN_DIR ${CMAKE_CURRENT_SOURCE_DIR}/mnn)

add_library(offka_engine SHARED engine_stub.cpp)

target_include_directories(offka_engine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_link_libraries(offka_engine
    log          # __android_log_print for JNI-side diagnostics
)

# ---------------------------------------------------------------------------
# Stage 2 template (uncomment when MNN artifacts are placed into cpp/mnn/<abi>/):
#
# add_library(MNN SHARED IMPORTED)
# set_target_properties(MNN PROPERTIES IMPORTED_LOCATION
#     ${OFFKA_MNN_DIR}/${ANDROID_ABI}/libMNN.so)
#
# add_library(llm SHARED IMPORTED)
# set_target_properties(llm PROPERTIES IMPORTED_LOCATION
#     ${OFFKA_MNN_DIR}/${ANDROID_ABI}/libllm.so)
#
# target_include_directories(offka_engine PRIVATE ${OFFKA_MNN_DIR}/include)
# target_link_libraries(offka_engine MNN llm)
# ---------------------------------------------------------------------------
