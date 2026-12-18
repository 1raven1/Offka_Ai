cmake_minimum_required(VERSION 3.22.1)
project(offka_engine CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# MNN sources live in ml_tools/MNN (cloned, git-ignored). See ml_tools/README.md.
set(OFFKA_MNN_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../ml_tools/MNN")
# Prebuilt arm64-v8a libraries produced by ml_tools/build_mnn_android.ps1 land here.
set(OFFKA_MNN_LIB_DIR "${CMAKE_CURRENT_SOURCE_DIR}/mnn/${ANDROID_ABI}")

file(GLOB OFFKA_MNN_LIBS "${OFFKA_MNN_LIB_DIR}/*.so")
set(OFFKA_IMPORTED_MNN "")

foreach (mnn_lib IN LISTS OFFKA_MNN_LIBS)
    get_filename_component(lib_name_we "${mnn_lib}" NAME_WE)          # libMNN -> MNN, libMNN_Express -> MNN_Express
    string(REGEX REPLACE "^lib" "" imported_name "${lib_name_we}")
    add_library(${imported_name} SHARED IMPORTED)
    set_target_properties(${imported_name} PROPERTIES IMPORTED_LOCATION "${mnn_lib}")
    list(APPEND OFFKA_IMPORTED_MNN ${imported_name})
endforeach()

# 16 KB page size is required on Android 15+ devices.
set(OFFKA_PAGE_SIZE_OPTION "-Wl,-z,max-page-size=16384")

if (OFFKA_IMPORTED_MNN)
    message(STATUS "Offka: linking MNN from ${OFFKA_MNN_LIB_DIR}: ${OFFKA_MNN_LIBS}")

    add_library(offka_llm_jni SHARED mnn_jni.cpp)

    target_include_directories(offka_llm_jni PRIVATE
        "${OFFKA_MNN_ROOT}/include"
        "${OFFKA_MNN_ROOT}/transformers/llm/engine/include"
    )

    target_link_libraries(offka_llm_jni android log ${OFFKA_IMPORTED_MNN})
    target_link_options(offka_llm_jni PRIVATE ${OFFKA_PAGE_SIZE_OPTION})
else()
    message(STATUS "Offka: no MNN .so found in ${OFFKA_MNN_LIB_DIR} -> building the stub engine only")

    add_library(offka_engine SHARED engine_stub.cpp)
    target_link_options(offka_engine PRIVATE ${OFFKA_PAGE_SIZE_OPTION})
endif()
