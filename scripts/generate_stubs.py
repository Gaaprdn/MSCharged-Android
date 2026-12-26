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
#include <sched.h>
#include <errno.h>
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
            if (dladdr(frames[i], &info) && info.dli_fname && strstr(info.dli_fname, "recomp.PrdnID.MSCharged")) ours = true;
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
// Jika sebuah thread dibatasi ke sebagian core, buka lagi ke semua core.
// Batas cpuset dari Android tetap berlaku; hasilnya dicatat di logcat.
static void* unpin(void*) {
    int ncpu = (int)sysconf(_SC_NPROCESSORS_CONF);
    int logs = 0;
    for (int round = 0;; round++) {
        DIR* dir = opendir("/proc/self/task");
        if (dir) {
            while (dirent* e = readdir(dir)) {
                int tid = atoi(e->d_name);
                cpu_set_t now;
                if (tid <= 0 || sched_getaffinity(tid, sizeof now, &now)) continue;
                char path[64], name[32] = {0};
                snprintf(path, sizeof path, "/proc/self/task/%d/comm", tid);
                int fd = open(path, O_RDONLY);
                if (fd >= 0) { read(fd, name, sizeof name - 1); close(fd); }
                name[strcspn(name, "\\n")] = 0;
                int before = CPU_COUNT(&now);
                // Sekali di awal (ronde 5 = 10 detik): keadaan tiap thread.
                if (round == 5)
                    __android_log_print(ANDROID_LOG_INFO, "Recharged", "CPU: thread %s: boleh pakai %d/%d core",
                        name, before, ncpu);
                if (before >= ncpu) continue;
                cpu_set_t all;
                CPU_ZERO(&all);
                for (int i = 0; i < ncpu && i < CPU_SETSIZE; i++) CPU_SET(i, &all);
                int error = sched_setaffinity(tid, sizeof all, &all) ? errno : 0;
                int after = sched_getaffinity(tid, sizeof now, &now) ? 0 : CPU_COUNT(&now);
                if (logs < 60) {
                    logs++;
                    __android_log_print(ANDROID_LOG_WARN, "Recharged", "CPU: thread %s dibatasi %d core, sesudah dibuka %d (errno %d)",
                        name, before, after, error);
                }
            }
            closedir(dir);
        }
        if (round == 5) {
            char set[128] = {0};
            int fd = open("/proc/self/cpuset", O_RDONLY);
            if (fd >= 0) { read(fd, set, sizeof set - 1); close(fd); }
            set[strcspn(set, "\\n")] = 0;
            __android_log_print(ANDROID_LOG_INFO, "Recharged", "CPU: cpuset %s", set);
        }
        sleep(2);
    }
    return nullptr;
}
// Tiap 5 detik catat 4 thread paling sibuk: persen satu core dan nomor core-nya.
static void* load(void*) {
    static int ids[512]; static long ticks[512];
    const long hz = sysconf(_SC_CLK_TCK);
    for (;;) {
        sleep(5);
        struct { int pct, cpu; char name[32]; } top[4] = {};
        DIR* dir = opendir("/proc/self/task");
        if (!dir) continue;
        while (dirent* e = readdir(dir)) {
            int tid = atoi(e->d_name);
            if (tid <= 0) continue;
            char path[64], stat[512] = {0};
            snprintf(path, sizeof path, "/proc/self/task/%d/stat", tid);
            int fd = open(path, O_RDONLY);
            if (fd < 0) continue;
            read(fd, stat, sizeof stat - 1); close(fd);
            char* open_ = strchr(stat, '('); char* close_ = strrchr(stat, ')');
            if (!open_ || !close_) continue;
            unsigned long user = 0, sys = 0; int cpu = -1;
            char* rest = close_ + 2;
            int field = 3;
            for (char* t = strtok(rest, " "); t; t = strtok(nullptr, " "), field++) {
                if (field == 14) user = strtoul(t, nullptr, 10);
                if (field == 15) sys = strtoul(t, nullptr, 10);
                if (field == 39) cpu = atoi(t);
            }
            int slot = tid % 512;
            long now = (long)(user + sys);
            int pct = ids[slot] == tid ? (int)((now - ticks[slot]) * 100 / (hz * 5)) : 0;
            ids[slot] = tid; ticks[slot] = now;
            for (int i = 0; i < 4; i++) {
                if (pct <= top[i].pct) continue;
                for (int j = 3; j > i; j--) top[j] = top[j - 1];
                top[i].pct = pct; top[i].cpu = cpu;
                snprintf(top[i].name, sizeof top[i].name, "%.*s", (int)(close_ - open_ - 1), open_ + 1);
                break;
            }
        }
        closedir(dir);
        for (int i = 0; i < 4; i++)
            if (top[i].pct > 0)
                __android_log_print(ANDROID_LOG_INFO, "Recharged", "BEBAN: %s %d%% core %d", top[i].name, top[i].pct, top[i].cpu);
    }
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
    (void)watch;
    pthread_t w; pthread_create(&w, nullptr, load, nullptr);
    pthread_t u; pthread_create(&u, nullptr, unpin, nullptr);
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
