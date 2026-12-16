/* Preloaded into every GSI process: programs from the GSI folder are
 * started through the GSI's own linker64 instead of the phone's. */
#include <errno.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/syscall.h>
#include <unistd.h>

#define MAX_ARGS 4096

extern char **environ;

/* Returns the path inside the GSI folder, or NULL if it is not a GSI program. */
static const char *map(const char *path, char *buf) {
    const char *root = getenv("EMU_ROOT");
    if (!root || !path) return NULL;
    size_t n = strlen(root);
    if (!strncmp(path, root, n) && path[n] == '/') return path;
    const char *name = NULL;
    if (!strncmp(path, "/system/bin/", 12)) name = path + 12;
    else if (!strncmp(path, "/bin/", 5)) name = path + 5;
    if (!name) return NULL;
    snprintf(buf, PATH_MAX, "%s/%s", root, name);
    return buf;
}

static int sys_execve(const char *path, char *const argv[], char *const envp[]) {
    return (int) syscall(SYS_execve, path, argv, envp);
}

int execve(const char *path, char *const argv[], char *const envp[]) {
    char buf[PATH_MAX], linker[PATH_MAX];
    const char *target = map(path, buf);
    if (!target) return sys_execve(path, argv, envp);
    if (access(target, X_OK)) return -1; /* not in the GSI: do not fall back to the phone */

    int argc = 0;
    while (argv[argc]) argc++;
    if (argc >= MAX_ARGS) {
        errno = E2BIG;
        return -1;
    }
    /* on the stack, because this may run after vfork */
    char *args[argc + 4];
    int i = 0;
#ifdef EMU_TEST
    args[i++] = getenv("EMU_RUNNER");
#endif
    snprintf(linker, sizeof linker, "%s/linker64", getenv("EMU_ROOT"));
    args[i++] = linker;
    args[i++] = (char *) target;
    for (int a = 1; a < argc; a++) args[i++] = argv[a];
    args[i] = NULL;
    return sys_execve(args[0], args, envp);
}

int execv(const char *path, char *const argv[]) {
    return execve(path, argv, environ);
}

/* libc's own execvp calls execve internally, so it has to be replaced too */
int execvpe(const char *file, char *const argv[], char *const envp[]) {
    if (strchr(file, '/')) return execve(file, argv, envp);
    const char *root = getenv("EMU_ROOT");
    if (!root) {
        errno = ENOENT;
        return -1;
    }
    char buf[PATH_MAX];
    snprintf(buf, sizeof buf, "%s/%s", root, file);
    return execve(buf, argv, envp);
}

int execvp(const char *file, char *const argv[]) {
    return execvpe(file, argv, environ);
}
