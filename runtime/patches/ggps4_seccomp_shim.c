#define _GNU_SOURCE
#include <errno.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/syscall.h>
#include <ucontext.h>
#include <unistd.h>

#ifndef SYS_SECCOMP
#define SYS_SECCOMP 1
#endif
#ifndef SYS_faccessat2
#define SYS_faccessat2 439
#endif
#ifndef SYS_faccessat
#define SYS_faccessat 48
#endif

static uint8_t g_altstack[65536];

static void ggps4_sigsys_handler(int signo, siginfo_t *info, void *uctx) {
    (void)signo;
    if (!info || !uctx) return;
    ucontext_t *ctx = (ucontext_t *)uctx;
    long nr = info->si_syscall;

#ifdef __aarch64__
    uint64_t pc = ctx->uc_mcontext.pc;
    if (nr == SYS_faccessat2) {
        register long x8 asm("x8") = SYS_faccessat;
        register long x0 asm("x0") = (long)ctx->uc_mcontext.regs[0];
        register long x1 asm("x1") = (long)ctx->uc_mcontext.regs[1];
        register long x2 asm("x2") = (long)ctx->uc_mcontext.regs[2];
        asm volatile("svc #0" : "+r"(x0) : "r"(x8), "r"(x1), "r"(x2) : "memory", "cc");
        ctx->uc_mcontext.regs[0] = (uint64_t)x0;
    } else {
        char msg[96];
        int len = snprintf(msg, sizeof(msg), "[GGPS4-SECCOMP] Trapped blocked syscall #%ld -> -ENOSYS\n", nr);
        if (len > 0) (void)write(2, msg, (size_t)len);
        ctx->uc_mcontext.regs[0] = (uint64_t)(-ENOSYS);
    }
    // Advance PC only if it still points at svc #0 (0xd4000001)
    if (pc >= 4 && (*(uint32_t *)pc) == 0xd4000001U) {
        ctx->uc_mcontext.pc += 4;
    }
#endif
}

__attribute__((constructor))
static void ggps4_install_seccomp_shim(void) {
    stack_t ss;
    ss.ss_sp = g_altstack;
    ss.ss_size = sizeof(g_altstack);
    ss.ss_flags = 0;
    sigaltstack(&ss, NULL);

    struct sigaction sa;
    sa.sa_sigaction = ggps4_sigsys_handler;
    sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    sigemptyset(&sa.sa_mask);
    sigaction(SIGSYS, &sa, NULL);
}
