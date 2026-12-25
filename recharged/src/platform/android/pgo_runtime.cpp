#if defined(__ANDROID__) && defined(MSCHARGED_PGO_GENERATE)

#include <cstdio>

extern "C" {
__attribute__((weak)) void __llvm_profile_set_filename(const char* name);
__attribute__((weak)) int __llvm_profile_write_file(void);
}

namespace {

__attribute__((constructor)) void mscharged_pgo_init() {
  if (__llvm_profile_set_filename) {
    // %m writes one file per shared object signature (libmain.so and recharged_game_eu.so),
    // %p appends the PID so multiple sessions do not overwrite each other.
    __llvm_profile_set_filename("./logs/pgo_%m_%p.profraw");
  }
}

__attribute__((destructor)) void mscharged_pgo_fini() {
  if (__llvm_profile_write_file) {
    const int rc = __llvm_profile_write_file();
    if (rc != 0) {
      std::fprintf(stderr, "PGO: __llvm_profile_write_file returned %d\n", rc);
    }
  }
}

} // namespace

#endif
