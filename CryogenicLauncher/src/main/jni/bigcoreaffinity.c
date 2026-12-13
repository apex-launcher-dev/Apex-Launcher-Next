//
// Created by maks on 19.06.2023.
//

#define _GNU_SOURCE // we are GNU GPLv3

#include <linux/limits.h>
#include <unistd.h>
#include <stdio.h>
#include <fcntl.h>
#include <stdlib.h>
#include <sched.h>
#include <string.h>
#include <errno.h>

#define FREQ_MAX 256
#define MAX_CPU_CORES 64

void bigcore_format_cpu_path(char* buffer, unsigned int cpu_core) {
    snprintf(buffer, PATH_MAX, "/sys/devices/system/cpu/cpu%i/cpufreq/cpuinfo_max_freq", cpu_core);
}

void bigcore_set_affinity() {
    const char* custom_mask_env = getenv("APEX_BIGCORE_MASK");
    if (custom_mask_env != NULL && custom_mask_env[0] != '\0') {
        char* endptr = NULL;
        unsigned long long mask = strtoull(custom_mask_env, &endptr, 0);
        if (endptr != custom_mask_env && mask != 0ULL) {
            cpu_set_t custom_set;
            CPU_ZERO(&custom_set);
            for (unsigned int cpu = 0; cpu < MAX_CPU_CORES; cpu++) {
                if ((mask & (1ULL << cpu)) != 0ULL) {
                    CPU_SET_S(cpu, CPU_SETSIZE, &custom_set);
                }
            }
            if (sched_setaffinity(0, CPU_SETSIZE, &custom_set) == 0) {
                printf("bigcore: forced affinity via APEX_BIGCORE_MASK=0x%llx\n", mask);
                return;
            }
        }
    }

    char path_buffer[PATH_MAX];
    char freq_buffer[FREQ_MAX];
    unsigned long core_freqs[MAX_CPU_CORES];
    unsigned long max_freq = 0;
    unsigned int corecnt = 0;
    unsigned int big_core_id = 0;

    memset(core_freqs, 0, sizeof(core_freqs));

    while (corecnt < MAX_CPU_CORES) {
        bigcore_format_cpu_path(path_buffer, corecnt);
        int corefreqfd = open(path_buffer, O_RDONLY);
        if (corefreqfd == -1) {
            break;
        }
        ssize_t read_count = read(corefreqfd, freq_buffer, FREQ_MAX - 1);
        close(corefreqfd);
        if (read_count > 0) {
            freq_buffer[read_count] = '\0';
            char* discard = NULL;
            unsigned long core_freq = strtoul(freq_buffer, &discard, 10);
            core_freqs[corecnt] = core_freq;
            if (core_freq >= max_freq) {
                max_freq = core_freq;
                big_core_id = corecnt;
            }
        }
        corecnt++;
    }

    if (corecnt == 0 || max_freq == 0) {
        printf("bigcore: unable to read CPU frequencies, skipping affinity\n");
        return;
    }

    // Bind across all performance/prime cores (>= 70% of max frequency) for big.LITTLE SoCs
    unsigned long perf_threshold = (max_freq / 100UL) * 70UL;
    cpu_set_t bigcore_affinity_set;
    CPU_ZERO(&bigcore_affinity_set);
    unsigned int selected_count = 0;
    for (unsigned int i = 0; i < corecnt; i++) {
        if (core_freqs[i] >= perf_threshold) {
            CPU_SET_S(i, CPU_SETSIZE, &bigcore_affinity_set);
            selected_count++;
        }
    }
    if (selected_count == 0) {
        CPU_SET_S(big_core_id, CPU_SETSIZE, &bigcore_affinity_set);
        selected_count = 1;
    }

    printf("bigcore: max_freq=%lu Hz, selected %u big/performance core(s) (primary=%u)\n",
           max_freq, selected_count, big_core_id);
    int result = sched_setaffinity(0, CPU_SETSIZE, &bigcore_affinity_set);
    if (result != 0) {
        printf("bigcore: setting affinity failed: %s\n", strerror(errno));
    } else {
        printf("bigcore: forced current thread onto big/performance cluster\n");
    }
}