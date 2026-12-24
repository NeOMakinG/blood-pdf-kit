// Thin JNI shim over the Blood C ABI (libpdfk.so). No logic here; see docs/abi.md.
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

extern int64_t pdfk_page_count(const uint8_t *, size_t);
extern int64_t pdfk_select(const uint8_t *, size_t, const uint8_t *, size_t, uint8_t *, size_t);
extern int64_t pdfk_merge(const uint8_t *, size_t, uint8_t *, size_t);
extern int64_t pdfk_text(const uint8_t *, size_t, uint8_t *, size_t);
extern int64_t pdfk_check_spec(const uint8_t *, size_t, uint64_t);
extern uint64_t pdfk_version(void);
extern int32_t blood_cdylib_last_trap(void); /* matches the generated header */

static void set_err(JNIEnv *e, jlongArray err, jlong v) { (*e)->SetLongArrayRegion(e, err, 0, 1, &v); }
#define E_ALLOC (-98)
#define E_TRAP (-99)

static uint8_t *pin(JNIEnv *e, jbyteArray a, jsize *n) {
  *n = (*e)->GetArrayLength(e, a);
  uint8_t *p = malloc(*n ? *n : 1);
  if (p) (*e)->GetByteArrayRegion(e, a, 0, *n, (jbyte *)p);
  return p;
}

/* Returns the output bytes, or null with *err set to the negative ABI code. */
typedef int64_t (*fill_fn)(void *ctx, uint8_t *out, size_t cap);
static jbyteArray run(JNIEnv *e, fill_fn f, void *ctx, jlongArray errOut) {
  size_t cap = 1 << 16;
  uint8_t *buf = malloc(cap);
  if (!buf) { set_err(e, errOut, E_ALLOC); return NULL; }
  int64_t n = f(ctx, buf, cap);
  if (n > 0x7fffffffLL) { free(buf); set_err(e, errOut, E_ALLOC); return NULL; }
  if (n > 0 && (size_t)n > cap) { free(buf); cap = (size_t)n; buf = malloc(cap); if (!buf) { set_err(e, errOut, E_ALLOC); return NULL; } n = f(ctx, buf, cap); }
  jlong code = n;
  if (n >= 0 && blood_cdylib_last_trap() != 0) code = E_TRAP; /* trapped call */
  else if (n >= 0 && (size_t)n > cap) code = E_ALLOC;
  set_err(e, errOut, code);
  jbyteArray out = NULL;
  if (code >= 0) {
    out = (*e)->NewByteArray(e, (jsize)code);
    if (out) (*e)->SetByteArrayRegion(e, out, 0, (jsize)code, (jbyte *)buf);
    else set_err(e, errOut, E_ALLOC); /* OutOfMemoryError is pending; Kotlin sees it first */
  }
  free(buf);
  return out;
}

struct sel { const uint8_t *d; size_t dn; const uint8_t *s; size_t sn; };
static int64_t f_select(void *c, uint8_t *o, size_t cap) { struct sel *x = c; return pdfk_select(x->d, x->dn, x->s, x->sn, o, cap); }
static int64_t f_merge(void *c, uint8_t *o, size_t cap) { struct sel *x = c; return pdfk_merge(x->d, x->dn, o, cap); }
static int64_t f_text(void *c, uint8_t *o, size_t cap) { struct sel *x = c; return pdfk_text(x->d, x->dn, o, cap); }

JNIEXPORT jlong JNICALL Java_dev_bloodkit_pdf_PdfCore_nVersion(JNIEnv *e, jclass c) { return (jlong)pdfk_version(); }

JNIEXPORT jlong JNICALL Java_dev_bloodkit_pdf_PdfCore_nPageCount(JNIEnv *e, jclass c, jbyteArray d) {
  jsize n; uint8_t *p = pin(e, d, &n); if (!p) return E_ALLOC;
  int64_t r = pdfk_page_count(p, n); free(p);
  return (r >= 0 && blood_cdylib_last_trap() != 0) ? E_TRAP : r;
}

JNIEXPORT jlong JNICALL Java_dev_bloodkit_pdf_PdfCore_nCheckSpec(JNIEnv *e, jclass c, jstring spec, jlong total) {
  const char *s = (*e)->GetStringUTFChars(e, spec, NULL);
  if (!s) return E_ALLOC;
  int64_t r = pdfk_check_spec((const uint8_t *)s, strlen(s), (uint64_t)total);
  (*e)->ReleaseStringUTFChars(e, spec, s);
  return (r >= 0 && blood_cdylib_last_trap() != 0) ? E_TRAP : r;
}

JNIEXPORT jbyteArray JNICALL Java_dev_bloodkit_pdf_PdfCore_nSelect(JNIEnv *e, jclass c, jbyteArray d, jstring spec, jlongArray err) {
  jsize n; uint8_t *p = pin(e, d, &n); if (!p) { set_err(e, err, E_ALLOC); return NULL; }
  const char *s = (*e)->GetStringUTFChars(e, spec, NULL);
  if (!s) { free(p); set_err(e, err, E_ALLOC); return NULL; }
  struct sel x = { p, (size_t)n, (const uint8_t *)s, strlen(s) };
  jbyteArray r = run(e, f_select, &x, err);
  (*e)->ReleaseStringUTFChars(e, spec, s); free(p); return r;
}

JNIEXPORT jbyteArray JNICALL Java_dev_bloodkit_pdf_PdfCore_nMerge(JNIEnv *e, jclass c, jbyteArray frames, jlongArray err) {
  jsize n; uint8_t *p = pin(e, frames, &n); if (!p) { set_err(e, err, E_ALLOC); return NULL; }
  struct sel x = { p, (size_t)n, NULL, 0 };
  jbyteArray r = run(e, f_merge, &x, err); free(p); return r;
}

JNIEXPORT jbyteArray JNICALL Java_dev_bloodkit_pdf_PdfCore_nText(JNIEnv *e, jclass c, jbyteArray d, jlongArray err) {
  jsize n; uint8_t *p = pin(e, d, &n); if (!p) { set_err(e, err, E_ALLOC); return NULL; }
  struct sel x = { p, (size_t)n, NULL, 0 };
  jbyteArray r = run(e, f_text, &x, err); free(p); return r;
}
