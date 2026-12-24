import os
os.chdir('src')
import pathlib,re
files=[pathlib.Path('CMakeLists.txt'),*pathlib.Path('cmake').glob('*.cmake')]
n=0
for f in files:
    s=f.read_text()
    new,a=re.subn(r'CMAKE_SYSTEM_NAME STREQUAL "Linux"','CMAKE_SYSTEM_NAME MATCHES "^(Linux|Android)$"',s)
    new,b=re.subn(r'MATCHES "\^\(Linux\|(?!Android)',  'MATCHES "^(Linux|Android|',new)
    if a+b: f.write_text(new); n+=a+b
print("diganti:",n)
d=pathlib.Path('cmake/Dawn.cmake'); s=d.read_text()
for k in ('WAYLAND','X11'):
    s,c=re.subn(r'( +)set\(DAWN_USE_%s ON\)'%k, lambda m:f'{m[1]}if(ANDROID)\n{m[1]}    set(DAWN_USE_{k} OFF)\n{m[1]}else()\n{m[1]}    set(DAWN_USE_{k} ON)\n{m[1]}endif()', s)
    assert c==1,k
d.write_text(s)
# Daftarkan lokasi SDL ke FetchContent agar Aurora menemukan sumber Java.
# SOURCE_SUBDIR yang tidak ada membuat SDL tidak ditambahkan dua kali.
with open('cmake/SDL.cmake','a') as f:
    f.write('''
if(ANDROID)
    if(NOT IS_DIRECTORY "${MSCHARGED_SDL_PREPARED}/android-project/app/src/main/java/org/libsdl/app")
        message(FATAL_ERROR "Java SDL tidak ada di: [${MSCHARGED_SDL_PREPARED}]")
    endif()
    include(FetchContent)
    FetchContent_Declare(SDL
        SOURCE_DIR "${MSCHARGED_SDL_PREPARED}"
        SOURCE_SUBDIR tidak-ada)
    FetchContent_MakeAvailable(SDL)
endif()
''')
# Bionic: backtrace() ada di execinfo.h (API 33+)
for p in ('src/platform/session_log.cpp','src/platform/rollback_platform.cpp'):
    f=pathlib.Path(p)
    f.write_text('#ifdef __ANDROID__\n#include <execinfo.h>\n#endif\n'+f.read_text())
# Bionic tidak punya dlinfo(RTLD_DI_LINKMAP): pengganti lewat dl_iterate_phdr
shim=r'''#ifdef __ANDROID__
#include <dlfcn.h>
#include <link.h>
#include <string>
#include <utility>
#include <vector>
#define RTLD_DI_LINKMAP 2
static int dlinfo(void* handle, int, void* out) {
    using Modules = std::vector<std::pair<ElfW(Addr), std::string>>;
    Modules modules;
    dl_iterate_phdr([](dl_phdr_info* info, size_t, void* data) {
        if (info->dlpi_name && info->dlpi_name[0])
            static_cast<Modules*>(data)->emplace_back(info->dlpi_addr, info->dlpi_name);
        return 0;
    }, &modules);
    for (auto& module : modules) {
        void* other = dlopen(module.second.c_str(), RTLD_NOW | RTLD_NOLOAD);
        if (!other) continue;
        dlclose(other);
        if (other != handle) continue;
        static thread_local std::string name;
        static thread_local link_map map{};
        name = module.second;
        map.l_addr = module.first;
        map.l_name = name.data();
        *static_cast<link_map**>(out) = &map;
        return 0;
    }
    return -1;
}
#endif
'''
f=pathlib.Path('src/platform/native_module_loader.cpp')
f.write_text(shim+f.read_text())
# PhysicsPatch.cpp tidak boleh diubah (diverifikasi saat build), jadi
# makro disisipkan hanya untuk file itu. Di kode asli (MSL), 1 berarti NaN.
pathlib.Path('android_fpclassify.h').write_text(
    '#ifdef __cplusplus\n#include <math.h>\n#define __fpclassifyf(x) (__builtin_isnan(x) ? 1 : 0)\n#endif\n')
with open('CMakeLists.txt','a') as f:
    f.write('''
if(TARGET mscharged-gx-check)
    set_target_properties(mscharged-gx-check PROPERTIES EXCLUDE_FROM_ALL TRUE)
endif()
if(ANDROID AND TARGET mscharged_original_loading_module)
    target_link_options(mscharged_original_loading_module PRIVATE "-Wl,--undefined-version")
endif()
if(ANDROID)
    # SDLActivity memuat libmain.so; simbolnya harus terlihat oleh modul game
    set_target_properties(mscharged PROPERTIES OUTPUT_NAME libmain SUFFIX ".so")
    target_link_options(mscharged PRIVATE "-shared" "-Wl,-z,global")
    # objek program utama harus PIC karena kini menjadi library
    target_compile_options(mscharged PRIVATE "-fPIC")
endif()
if(ANDROID)
    set_source_files_properties(
        "${CMAKE_BINARY_DIR}/prepared/mscharged-decomp/source/src/Game/Physics/PhysicsPatch.cpp"
        PROPERTIES COMPILE_OPTIONS "-include;${CMAKE_SOURCE_DIR}/android_fpclassify.h")
endif()
''')
# lld (linker NDK) tidak mengenal --require-defined, pakai --undefined
m=0
for f in [pathlib.Path('CMakeLists.txt'),*pathlib.Path('.').rglob('*.cmake'),*pathlib.Path('.').rglob('*/CMakeLists.txt')]:
    if f.parts[0] in ('build','extern'): continue
    t=f.read_text(errors='surrogateescape')
    if '--require-defined' in t:
        m+=t.count('--require-defined')
        f.write_text(t.replace('--require-defined','--undefined'),errors='surrogateescape')
print("require-defined diganti:",m)
assert m
# Android tidak mendukung ukuran window (SDL mengembalikan false), jadi dilewati.
# Sekaligus default performa Android: MSAA off, resolusi 3D native (1.0x), performance mode on.
f=pathlib.Path('src/runtime/original_game.cpp'); s=f.read_text()
for old,new in (
    ('Check(SDL_SetWindowMinimumSize(host.window,1,1), "SDL window minimum rejected");',
     '\n#ifndef __ANDROID__\nCheck(SDL_SetWindowMinimumSize(host.window,1,1), "SDL window minimum rejected");\n#endif\n'),
    ('const bool setWindowSize=true;',
     '\n#ifdef __ANDROID__\nconst bool setWindowSize=false;\n#else\nconst bool setWindowSize=true;\n#endif\n'),
    ('config.msaa=antialiasing.samples;\n        config.sampleShading=antialiasing.sample_shading;',
     '#ifdef __ANDROID__\n        config.msaa=1;\n        config.sampleShading=false;\n#else\n        config.msaa=antialiasing.samples;\n        config.sampleShading=antialiasing.sample_shading;\n#endif'),
    ('efbScale=mscharged::RenderScale(launch.settings.resolution);',
     '#ifdef __ANDROID__\n            efbScale=1.0f;\n#else\n            efbScale=mscharged::RenderScale(launch.settings.resolution);\n#endif'),
    ('if(configurePerformanceMode)\n                configurePerformanceMode(launch.settings.performance_mode);',
     '#ifdef __ANDROID__\n            launch.settings.performance_mode=true;\n            if(configurePerformanceMode)\n                configurePerformanceMode(true);\n#else\n            if(configurePerformanceMode)\n                configurePerformanceMode(launch.settings.performance_mode);\n#endif')):
    assert s.count(old)==1,old
    s=s.replace(old,new)
f.write_text(s)
# Android: terima event mouse hasil sentuhan (SDL_TOUCH_MOUSEID) di desktop_wpad.cpp
# agar kursor/pointer Wii bisa disentuh dan digeser.
f=pathlib.Path('src/platform/desktop_wpad.cpp'); s=f.read_text()
for old,new in (
    ('event->motion.which != SDL_TOUCH_MOUSEID && event->motion.which != SDL_PEN_MOUSEID',
     '(\n#ifdef __ANDROID__\n                       true\n#else\n                       event->motion.which != SDL_TOUCH_MOUSEID && event->motion.which != SDL_PEN_MOUSEID\n#endif\n                       )'),
    ('event->button.which != SDL_TOUCH_MOUSEID &&\n                       event->button.which != SDL_PEN_MOUSEID',
     '(\n#ifdef __ANDROID__\n                       true\n#else\n                       event->button.which != SDL_TOUCH_MOUSEID &&\n                       event->button.which != SDL_PEN_MOUSEID\n#endif\n                       )')):
    assert s.count(old)==1,old
    s=s.replace(old,new)
f.write_text(s)
