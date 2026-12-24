// Benchmark/correctness CLI over the Blood core C ABI.
//   blood_cli extract <in.pdf> <spec> <out.pdf> [repeat]
//   blood_cli merge <out.pdf> <repeat> <in1.pdf> [in2.pdf ...]
//   blood_cli text <in.pdf> <out.txt> [repeat]
// Prints: ok <ms_median> <ms_min> <ms_max> <out_bytes> | err <code>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "pdfk.h"

static double now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }
static uint8_t *slurp(const char *p, size_t *n) {
  FILE *f = fopen(p, "rb"); if (!f) return NULL;
  fseek(f, 0, SEEK_END); *n = ftell(f); fseek(f, 0, SEEK_SET);
  uint8_t *b = malloc(*n ? *n : 1); if (fread(b, 1, *n, f) != *n) { fclose(f); free(b); return NULL; } fclose(f); return b;
}
static int cmp(const void *a, const void *b) { double x = *(double *)a, y = *(double *)b; return (x > y) - (x < y); }
static void report(double *ts, int n, long bytes) { qsort(ts, n, sizeof *ts, cmp); printf("ok %.3f %.3f %.3f %ld\n", ts[n / 2], ts[0], ts[n - 1], bytes); }

int main(int argc, char **argv) {
  if (argc < 3) return 2;
  if (!strcmp(argv[1], "extract") && argc >= 5) {
    size_t n; uint8_t *d = slurp(argv[2], &n); if (!d) { puts("err io"); return 1; }
    int rep = argc > 5 ? atoi(argv[5]) : 1; double *ts = malloc(rep * sizeof *ts); int64_t sz = 0; uint8_t *out = NULL;
    for (int i = 0; i < rep; i++) {
      double t0 = now_ms(); size_t cap = 1 << 20; out = realloc(out, cap);
      sz = pdfk_select(d, n, (const uint8_t *)argv[3], strlen(argv[3]), out, cap);
      if (sz > (int64_t)cap) { cap = sz; out = realloc(out, cap); sz = pdfk_select(d, n, (const uint8_t *)argv[3], strlen(argv[3]), out, cap); }
      if (sz >= 0 && blood_cdylib_last_trap() != 0) sz = -99;
      ts[i] = now_ms() - t0; if (sz < 0) { printf("err %ld\n", (long)sz); return 1; }
    }
    FILE *f = fopen(argv[4], "wb"); fwrite(out, 1, sz, f); fclose(f); report(ts, rep, sz); return 0;
  }
  if (!strcmp(argv[1], "merge") && argc >= 5) {
    int rep = atoi(argv[3]); size_t total = 0; int nin = argc - 4; uint8_t **in = malloc(nin * sizeof *in); size_t *ns = malloc(nin * sizeof *ns);
    for (int i = 0; i < nin; i++) { in[i] = slurp(argv[4 + i], &ns[i]); if (!in[i]) { puts("err io"); return 1; } total += ns[i] + 4; }
    uint8_t *fr = malloc(total); size_t o = 0;
    for (int i = 0; i < nin; i++) { uint32_t l = ns[i]; memcpy(fr + o, &l, 4); o += 4; memcpy(fr + o, in[i], ns[i]); o += ns[i]; }
    double *ts = malloc(rep * sizeof *ts); int64_t sz = 0; uint8_t *out = NULL;
    for (int i = 0; i < rep; i++) {
      double t0 = now_ms(); size_t cap = 1 << 20; out = realloc(out, cap);
      sz = pdfk_merge(fr, total, out, cap);
      if (sz > (int64_t)cap) { cap = sz; out = realloc(out, cap); sz = pdfk_merge(fr, total, out, cap); }
      if (sz >= 0 && blood_cdylib_last_trap() != 0) sz = -99;
      ts[i] = now_ms() - t0; if (sz < 0) { printf("err %ld\n", (long)sz); return 1; }
    }
    FILE *f = fopen(argv[2], "wb"); fwrite(out, 1, sz, f); fclose(f); report(ts, rep, sz); return 0;
  }
  if (!strcmp(argv[1], "text") && argc >= 4) {
    size_t n; uint8_t *d = slurp(argv[2], &n); if (!d) { puts("err io"); return 1; }
    int rep = argc > 4 ? atoi(argv[4]) : 1; double *ts = malloc(rep * sizeof *ts); int64_t sz = 0; uint8_t *out = NULL;
    for (int i = 0; i < rep; i++) {
      double t0 = now_ms(); size_t cap = 1 << 20; out = realloc(out, cap);
      sz = pdfk_text(d, n, out, cap);
      if (sz > (int64_t)cap) { cap = sz; out = realloc(out, cap); sz = pdfk_text(d, n, out, cap); }
      if (sz >= 0 && blood_cdylib_last_trap() != 0) sz = -99;
      ts[i] = now_ms() - t0; if (sz < 0) { printf("err %ld\n", (long)sz); return 1; }
    }
    FILE *f = fopen(argv[3], "wb"); fwrite(out, 1, sz, f); fclose(f); report(ts, rep, sz); return 0;
  }
  return 2;
}
