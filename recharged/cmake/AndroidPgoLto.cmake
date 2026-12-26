# Android PGO + ThinLTO configuration helper.
# Modes:
#   MSCHARGED_PGO_MODE: OFF | generate | use
#   MSCHARGED_PGO_PROFILE: path to merged .profdata file (required when mode=use)
#   MSCHARGED_ENABLE_THINLTO: OFF | ON

set(MSCHARGED_PGO_MODE "OFF" CACHE STRING "PGO mode for Android builds: OFF, generate, or use")
set_property(CACHE MSCHARGED_PGO_MODE PROPERTY STRINGS OFF generate use)
set(MSCHARGED_PGO_PROFILE "" CACHE FILEPATH "Path to merged LLVM .profdata file for MSCHARGED_PGO_MODE=use")
option(MSCHARGED_ENABLE_THINLTO "Enable ThinLTO (-flto=thin) for Android builds" OFF)
# Tanpa rekaman PGO: ThinLTO tetap aktif sebagai optimasi.
set(MSCHARGED_ENABLE_THINLTO ON)

# Kumpulkan library statis/objek yang ikut ditautkan ke sebuah target (libmain.so).
# Modul game (recharged_game_*.so) diproses terpisah di _mscharged_pgo_game_modules.
function(_mscharged_collect_linked_libs target out_var)
    set(_queue ${target})
    set(_seen "")
    set(_libs "")
    while(_queue)
        list(POP_FRONT _queue _item)
        # Bongkar generator expression seperti $<LINK_ONLY:nama>.
        string(REGEX REPLACE "^\\$<LINK_ONLY:(.+)>$" "\\1" _item "${_item}")
        if(NOT TARGET "${_item}")
            continue()
        endif()
        get_target_property(_alias "${_item}" ALIASED_TARGET)
        if(_alias)
            set(_item "${_alias}")
        endif()
        if(_item IN_LIST _seen)
            continue()
        endif()
        list(APPEND _seen "${_item}")
        get_target_property(_type "${_item}" TYPE)
        get_target_property(_imported "${_item}" IMPORTED)
        if(NOT _imported AND _type MATCHES "^(STATIC|OBJECT)_LIBRARY$")
            list(APPEND _libs "${_item}")
        endif()
        set(_props INTERFACE_LINK_LIBRARIES)
        if(NOT _type STREQUAL "INTERFACE_LIBRARY")
            list(APPEND _props LINK_LIBRARIES)
        endif()
        foreach(_prop IN LISTS _props)
            get_target_property(_deps "${_item}" ${_prop})
            if(_deps)
                list(APPEND _queue ${_deps})
            endif()
        endforeach()
    endwhile()
    set(${out_var} "${_libs}" PARENT_SCOPE)
endfunction()

# PGO untuk modul game: isi gameplay dan render ada di sini, bukan di libmain.so.
# Tiap .so punya penghitung profil sendiri, jadi ditulis ke pgo_game_<pid>.profraw.
function(_mscharged_pgo_game_modules mode main_targets)
    if(mode STREQUAL "generate")
        add_library(mscharged_pgo_game_runtime OBJECT "${CMAKE_SOURCE_DIR}/src/platform/android/pgo_runtime.cpp")
        set_target_properties(mscharged_pgo_game_runtime PROPERTIES POSITION_INDEPENDENT_CODE ON)
        target_compile_features(mscharged_pgo_game_runtime PRIVATE cxx_std_20)
        target_compile_definitions(mscharged_pgo_game_runtime PRIVATE
            MSCHARGED_PGO_GENERATE=1 MSCHARGED_PGO_PREFIX="pgo_game")
        target_compile_options(mscharged_pgo_game_runtime PRIVATE -fprofile-generate)
    endif()

    set(_done ${main_targets})
    get_property(_all DIRECTORY "${CMAKE_SOURCE_DIR}" PROPERTY BUILDSYSTEM_TARGETS)
    foreach(_module IN LISTS _all)
        # Ditandai oleh mscharged_optimize_game_module_port_sources.
        get_target_property(_is_game ${_module} MSCHARGED_PORT_SOURCES_O2)
        if(NOT _is_game)
            continue()
        endif()
        message(STATUS "Android PGO: modul game ${_module} (${mode})")
        _mscharged_collect_linked_libs(${_module} _libs)
        foreach(_t IN ITEMS ${_module} ${_libs})
            if(_t IN_LIST _done)
                continue()
            endif()
            list(APPEND _done ${_t})
            if(mode STREQUAL "generate")
                target_compile_options(${_t} PRIVATE -fprofile-generate)
            else()
                target_compile_options(${_t} PRIVATE
                    "-fprofile-use=${MSCHARGED_PGO_PROFILE}"
                    -Wno-profile-instr-out-of-date
                    -Wno-profile-instr-unprofiled)
            endif()
        endforeach()
        if(mode STREQUAL "generate")
            target_link_options(${_module} PRIVATE -fprofile-generate)
            target_link_libraries(${_module} PRIVATE mscharged_pgo_game_runtime)
        endif()
    endforeach()
endfunction()

function(mscharged_apply_android_pgo_lto)
    if(NOT ANDROID)
        return()
    endif()

    string(TOLOWER "${MSCHARGED_PGO_MODE}" _pgo_mode)
    if(NOT TARGET mscharged)
        return()
    endif()

    # Semua mode: modul game wajib memuat DesireUpdate::operator=<int>. Tanpa ini
    # build yang tidak meng-inline-nya (PGO) memanggil stub abort() (FC).
    get_property(_dir_targets DIRECTORY "${CMAKE_SOURCE_DIR}" PROPERTY BUILDSYSTEM_TARGETS)
    foreach(_module IN LISTS _dir_targets)
        get_target_property(_is_game ${_module} MSCHARGED_PORT_SOURCES_O2)
        if(_is_game)
            target_sources(${_module} PRIVATE "${CMAKE_SOURCE_DIR}/src/platform/android/desire_update_inst.cpp")
        endif()
    endforeach()
    _mscharged_collect_linked_libs(mscharged _libs)
    set(_targets mscharged ${_libs})
    if(NOT _pgo_mode STREQUAL "off" OR MSCHARGED_ENABLE_THINLTO)
        list(LENGTH _targets _count)
        message(STATUS "Android PGO/LTO: ${_count} target: ${_targets}")
    endif()

    if(_pgo_mode STREQUAL "generate")
        message(STATUS "Android PGO: generate (instrumenting libmain.so / Aurora)")
        target_sources(mscharged PRIVATE "${CMAKE_SOURCE_DIR}/src/platform/android/pgo_runtime.cpp")
        target_compile_definitions(mscharged PRIVATE MSCHARGED_PGO_GENERATE=1)
        target_link_options(mscharged PRIVATE -fprofile-generate)
        foreach(_t IN LISTS _targets)
            target_compile_options(${_t} PRIVATE -fprofile-generate)
        endforeach()
        # Target lain yang memakai library ini juga perlu runtime profil.
        foreach(_t IN LISTS _libs)
            target_link_options(${_t} INTERFACE -fprofile-generate)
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

    if(_pgo_mode STREQUAL "generate" OR _pgo_mode STREQUAL "use")
        _mscharged_pgo_game_modules("${_pgo_mode}" "${_targets}")
    endif()

    if(MSCHARGED_ENABLE_THINLTO)
        message(STATUS "Android ThinLTO: enabled (-flto=thin)")
        foreach(_t IN LISTS _targets)
            target_compile_options(${_t} PRIVATE -flto=thin)
        endforeach()
        target_link_options(mscharged PRIVATE -flto=thin -fuse-ld=lld)
    endif()
endfunction()
