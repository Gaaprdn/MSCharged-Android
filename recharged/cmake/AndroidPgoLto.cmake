# Android PGO + ThinLTO configuration helper.
# Modes:
#   MSCHARGED_PGO_MODE: OFF | generate | use
#   MSCHARGED_PGO_PROFILE: path to merged .profdata file (required when mode=use)
#   MSCHARGED_ENABLE_THINLTO: OFF | ON

set(MSCHARGED_PGO_MODE "OFF" CACHE STRING "PGO mode for Android builds: OFF, generate, or use")
set_property(CACHE MSCHARGED_PGO_MODE PROPERTY STRINGS OFF generate use)
set(MSCHARGED_PGO_PROFILE "" CACHE FILEPATH "Path to merged LLVM .profdata file for MSCHARGED_PGO_MODE=use")
option(MSCHARGED_ENABLE_THINLTO "Enable ThinLTO (-flto=thin) for Android builds" OFF)

function(mscharged_apply_android_pgo_lto)
    if(NOT ANDROID)
        return()
    endif()

    string(TOLOWER "${MSCHARGED_PGO_MODE}" _pgo_mode)
    set(_targets "")
    foreach(_candidate IN ITEMS
            mscharged
            mscharged_original_frontend_module_eu
            mscharged_original_frontend_module_us
            mscharged_original_frontend_module_jp
            mscharged_original_frontend_module_kr)
        if(TARGET ${_candidate})
            list(APPEND _targets ${_candidate})
            if(_candidate MATCHES "^mscharged_original_frontend_module_")
                target_sources(${_candidate} PRIVATE "${CMAKE_SOURCE_DIR}/src/platform/android/desire_update_inst.cpp")
            endif()
        endif()
    endforeach()

    if(_pgo_mode STREQUAL "generate")
        message(STATUS "Android PGO: generate (instrumenting libmain.so and game module)")
        foreach(_t IN LISTS _targets)
            target_sources(${_t} PRIVATE "${CMAKE_SOURCE_DIR}/src/platform/android/pgo_runtime.cpp")
            target_compile_definitions(${_t} PRIVATE MSCHARGED_PGO_GENERATE=1)
            target_compile_options(${_t} PRIVATE -fprofile-generate)
            target_link_options(${_t} PRIVATE -fprofile-generate)
        endforeach()
    elseif(_pgo_mode STREQUAL "use")
        if(MSCHARGED_PGO_PROFILE STREQUAL "" OR NOT EXISTS "${MSCHARGED_PGO_PROFILE}")
            message(FATAL_ERROR
                "MSCHARGED_PGO_MODE=use requires an existing MSCHARGED_PGO_PROFILE (.profdata). "
                "Got: '${MSCHARGED_PGO_PROFILE}'")
        endif()
        message(STATUS "Android PGO: use (${MSCHARGED_PGO_PROFILE})")
        foreach(_t IN LISTS _targets)
            target_compile_options(${_t} PRIVATE
                "-fprofile-use=${MSCHARGED_PGO_PROFILE}"
                -Wno-profile-instr-out-of-date
                -Wno-profile-instr-unprofiled)
        endforeach()
    elseif(NOT _pgo_mode STREQUAL "off" AND NOT _pgo_mode STREQUAL "")
        message(FATAL_ERROR "Invalid MSCHARGED_PGO_MODE='${MSCHARGED_PGO_MODE}'. Expected OFF, generate, or use.")
    endif()

    if(MSCHARGED_ENABLE_THINLTO)
        message(STATUS "Android ThinLTO: enabled (-flto=thin)")
        foreach(_t IN LISTS _targets)
            target_compile_options(${_t} PRIVATE -flto=thin)
            target_link_options(${_t} PRIVATE -flto=thin -fuse-ld=lld)
        endforeach()
    endif()
endfunction()
