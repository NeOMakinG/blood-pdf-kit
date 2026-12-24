// C ABI test: load libpdfk, exercise every pdfk_* export against fixtures.
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "pdfk.h"
#define LASTTRAP() blood_cdylib_last_trap()

static int fails = 0;
#define CHECK(c) do { if (!(c)) { printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #c); fails++; } } while (0)

static uint8_t *slurp(const char *p, size_t *n) {
  FILE *f = fopen(p, "rb"); if (!f) { perror(p); exit(2); }
  fseek(f, 0, SEEK_END); *n = ftell(f); fseek(f, 0, SEEK_SET);
  uint8_t *b = malloc(*n); fread(b, 1, *n, f); fclose(f); return b;
}

int main(int argc, char **argv) {
  const char *dir = argc > 1 ? argv[1] : "tests/fixtures";
  char path[512]; size_t n3, n5;
  snprintf(path, sizeof path, "%s/3pages.pdf", dir); uint8_t *d3 = slurp(path, &n3);
  snprintf(path, sizeof path, "%s/5pages.pdf", dir); uint8_t *d5 = slurp(path, &n5);

  CHECK(pdfk_version() == 1);
  CHECK(pdfk_page_count(d3, n3) == 3);
  CHECK(pdfk_page_count(d5, n5) == 5);
  CHECK(pdfk_page_count((const uint8_t *)"junk", 4) < 0);
  CHECK(pdfk_check_spec((const uint8_t *)"1-2", 3, 5) == 2);
  CHECK(pdfk_check_spec((const uint8_t *)"9", 1, 5) < 0);

  uint8_t out[1 << 16];
  int64_t sz = pdfk_select(d5, n5, (const uint8_t *)"2,4-5", 5, out, sizeof out);
  CHECK(sz > 0 && (size_t)sz <= sizeof out);
  CHECK(sz > 0 && (size_t)sz <= sizeof out && pdfk_page_count(out, sz) == 3);
  CHECK(pdfk_select(d5, n5, (const uint8_t *)"2,4-5", 5, out, 4) == sz); // size probe

  size_t fl = 8 + n3 + n5; uint8_t *fr = malloc(fl); size_t o = 0;
  uint32_t a = n3, b = n5;
  memcpy(fr + o, &a, 4); o += 4; memcpy(fr + o, d3, n3); o += n3;
  memcpy(fr + o, &b, 4); o += 4; memcpy(fr + o, d5, n5); o += n5;
  sz = pdfk_merge(fr, fl, out, sizeof out);
  CHECK(sz > 0 && (size_t)sz <= sizeof out && pdfk_page_count(out, sz) == 8);
  CHECK(pdfk_merge(fr, 3, out, sizeof out) < 0);

  sz = pdfk_text(d3, n3, out, sizeof out - 1);
  CHECK(sz > 0 && (size_t)sz < sizeof out); if (sz > 0 && (size_t)sz < sizeof out) out[sz] = 0; else out[0] = 0;
  CHECK(strstr((char *)out, "Page 2 hello") != NULL);

  // stable error codes
  CHECK(pdfk_page_count((const uint8_t *)"junk", 4) == -1);               // InvalidHeader
  CHECK(pdfk_check_spec((const uint8_t *)"9", 1, 5) == -14);             // InvalidPageRange
  CHECK(pdfk_check_spec((const uint8_t *)"\xff\xfe", 2, 3) == -18);      // bad UTF-8 arg
  CHECK(pdfk_merge(fr, 3, out, sizeof out) == -17);                      // bad frame
  uint8_t z[4] = {0, 0, 0, 0};
  CHECK(pdfk_merge(z, 4, out, sizeof out) == -17);                       // zero-length frame
  CHECK(pdfk_merge(z, 0, out, sizeof out) == -17);                       // no frames
  CHECK(pdfk_select(d5, n5, (const uint8_t *)"1,1,1", 5, out, sizeof out) > 0);
  // a refused call (aliased in/out) returns 0 AND records a trap: callers must check it
  uint8_t *al = malloc(n3 + 64); memcpy(al, d3, n3);
  (void)pdfk_text(al, n3, al, n3 + 64);
  CHECK(blood_cdylib_last_trap() != 0);
  (void)pdfk_page_count(d3, n3);
  CHECK(blood_cdylib_last_trap() == 0);
  free(al);

  printf(fails ? "ABI TESTS FAILED (%d)\n" : "ABI TESTS OK\n", fails);
  return fails ? 1 : 0;
}
