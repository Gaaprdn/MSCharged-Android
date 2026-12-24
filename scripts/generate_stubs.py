names=[n for n in open('perlu.txt').read().split() if n not in set(open('ada.txt').read().split())]
out=['''#include <android/log.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <dirent.h>
#include <fcntl.h>
#include <dlfcn.h>
#include <signal.h>
#include <string.h>
#include <sys/syscall.h>
#include <unwind.h>
static void* frames[48];
static volatile int depth, done;
static _Unwind_Reason_Code step(_Unwind_Context* c, void*) {
    if (depth >= 48) return _URC_END_OF_STACK;
    frames[depth++] = (void*)_Unwind_GetIP(c);
    return _URC_NO_REASON;
}
static void onDump(int) { depth = 0; _Unwind_Backtrace(step, nullptr); done = 1; }
static void dumpThreads(int at) {
    DIR* dir = opendir("/proc/self/task");
    if (!dir) return;
    while (dirent* e = readdir(dir)) {
        int tid = atoi(e->d_name);
        if (tid <= 0 || tid == gettid()) continue;
        char path[64], stat[256] = {0};
        snprintf(path, sizeof path, "/proc/self/task/%d/stat", tid);
        int fd = open(path, O_RDONLY);
        if (fd >= 0) { read(fd, stat, sizeof stat - 1); close(fd); }
        done = 0;
        if (syscall(SYS_tgkill, getpid(), tid, SIGRTMIN + 5)) continue;
        for (int i = 0; i < 100 && !done; i++) usleep(2000);
        if (!done) continue;
        bool ours = false; Dl_info info;
        for (int i = 0; i < depth; i++)
            if (dladdr(frames[i], &info) && info.dli_fname && strstr(info.dli_fname, "id.uji.recharged")) ours = true;
        if (!ours) continue;
        __android_log_print(ANDROID_LOG_WARN, "Recharged", "DUMP %ds thread %.40s", at, stat);
        for (int i = 0; i < depth; i++) {
            if (!dladdr(frames[i], &info) || !info.dli_fname) continue;
            const char* lib = strrchr(info.dli_fname, '/');
            __android_log_print(ANDROID_LOG_WARN, "Recharged", "  #%d %s +0x%zx %s", i, lib ? lib + 1 : info.dli_fname,
                (size_t)((char*)frames[i] - (char*)info.dli_fbase), info.dli_sname ? info.dli_sname : "?");
        }
    }
    closedir(dir);
}
static void* watch(void*) {
    sleep(8); dumpThreads(8);
    sleep(12); dumpThreads(20);
    return nullptr;
}
static int fds[2];
static void* pump(void*) {
    char buf[1024]; ssize_t n;
    while ((n = read(fds[0], buf, sizeof buf - 1)) > 0) {
        buf[n] = 0; __android_log_write(ANDROID_LOG_INFO, "Recharged", buf);
    }
    return nullptr;
}
__attribute__((constructor)) static void redirect() {
    if (const char* home = getenv("HOME")) chdir(home);
    struct sigaction action = {};
    action.sa_handler = onDump; action.sa_flags = SA_RESTART;
    sigaction(SIGRTMIN + 5, &action, nullptr);
    pthread_t w; pthread_create(&w, nullptr, watch, nullptr);
    if (pipe(fds)) return;
    setvbuf(stdout, nullptr, _IOLBF, 0); setvbuf(stderr, nullptr, _IONBF, 0);
    dup2(fds[1], 1); dup2(fds[1], 2);
    pthread_t t; pthread_create(&t, nullptr, pump, nullptr);
}''']
for i,n in enumerate(names):
    dtor=n.startswith('_Z') and n.endswith(('D0Ev','D1Ev','D2Ev'))
    end='' if dtor else ' abort();'
    out.append(f'extern "C" void stub{i}() __asm__("{n}");\nextern "C" void stub{i}() {{ __android_log_print(ANDROID_LOG_ERROR, "Recharged", "STUB: {n}");{end} }}')
open('apk/stubs.cpp','w').write('\n'.join(out)+'\n')
