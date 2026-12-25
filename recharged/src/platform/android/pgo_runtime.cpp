#if defined(__ANDROID__) && defined(MSCHARGED_PGO_GENERATE)

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <mutex>
#include <thread>
#include <unistd.h>

// Referensi kuat (bukan weak) supaya runtime profil pasti ikut ditautkan.
extern "C" {
void __llvm_profile_set_filename(const char* name);
int __llvm_profile_write_file(void);
}

#ifndef MSCHARGED_PGO_PREFIX
#define MSCHARGED_PGO_PREFIX "pgo"
#endif

// hidden: libmain.so dan modul game masing-masing menulis penghitungnya sendiri.
extern "C" __attribute__((visibility("hidden"))) void mscharged_pgo_flush() {
  static std::mutex mutex;
  const std::lock_guard<std::mutex> lock(mutex);
  const int rc = __llvm_profile_write_file();
  std::fprintf(stderr, "PGO: profil ditulis, kode %d\n", rc);
}

namespace {

__attribute__((constructor)) void mscharged_pgo_init() {
  // Runtime menyimpan pointernya, jadi buffer harus statis.
  static char path[512];
  const char* home = std::getenv("HOME");
  // Tanpa %m: setiap penulisan menimpa file dengan hitungan kumulatif.
  std::snprintf(path, sizeof path, "%s/logs/%s_%d.profraw", home ? home : ".",
                MSCHARGED_PGO_PREFIX,
                static_cast<int>(getpid()));
  __llvm_profile_set_filename(path);
  std::fprintf(stderr, "PGO: aktif, menulis ke %s\n", path);
  // Tulis berkala: profil tetap ada walau game crash atau dimatikan Android.
  std::thread([] {
    for (;;) {
      std::this_thread::sleep_for(std::chrono::seconds(30));
      mscharged_pgo_flush();
    }
  }).detach();
}

} // namespace

#endif
