/**
 * Public TypeScript API of blood-pdf-kit. Plain types only: no bridge (Nitro) types appear here,
 * so a change of the native binding layer does not change this contract.
 */

export type PdfErrorCode =
  | 'E_NOT_FOUND' | 'E_INVALID_PDF' | 'E_LOCKED' | 'E_WRONG_PASSWORD' | 'E_BAD_HANDLE'
  | 'E_BAD_PAGE' | 'E_RENDER' | 'E_WRITE' | 'E_ARG' | 'E_UNSUPPORTED'
  | `E_CORE_${number}`;

export class PdfError extends Error {
  constructor(public readonly code: PdfErrorCode, message?: string) {
    super(message ?? code);
    this.name = 'PdfError';
  }
}

/** Opaque document handle. Always call `close()` when done. */
export interface PdfDocument {
  readonly pageCount: number;
  /** Page size in PDF points (after rotation). */
  pageSize(page: number): Promise<{ width: number; height: number }>;
  /** Render to an image file. Width is in pixels, at most 16384 and 64 megapixels in total. */
  renderPage(page: number, options: RenderOptions): Promise<string>;
  /** Android needs API 35+ for text, search, formFields and passwords (`E_UNSUPPORTED` otherwise). Plain text of one page. */
  text(page: number): Promise<string>;
  search(query: string, options?: SearchOptions): Promise<SearchHit[]>;
  formFields(): Promise<FormField[]>;
  /** iOS only for now. Android returns `E_UNSUPPORTED`. */
  metadata(): Promise<Record<string, string>>;
  /** iOS only for now. */
  outline(): Promise<OutlineItem[]>;
  /** iOS only for now. Absolute rotation (multiples of 90) of the given pages, written to `outputPath`. */
  rotate(pages: number[], degrees: number, outputPath: string): Promise<void>;
  close(): Promise<void>;
}

export interface RenderOptions {
  width: number;
  outputPath: string;
  format?: 'png' | 'jpeg';
  /** JPEG quality 0-100. Default 85 (the native layers take 0.0-1.0 on iOS; the binding converts). */
  quality?: number;
}

export interface SearchOptions {
  caseSensitive?: boolean; // iOS only; Android is always case-insensitive
  limit?: number; // default 500
}

export interface SearchHit {
  page: number;
  /** Match rectangles in PDF points. Platform-specific coordinate space (iOS: unrotated page space, one box per match; Android: per-fragment boxes). */
  rects: { x: number; y: number; width: number; height: number }[];
  snippet: string;
}

export interface FormField {
  page: number;
  type: 'text' | 'button' | 'choice' | 'signature' | 'unknown';
  name?: string;
  label?: string;
  value?: string;
  readOnly?: boolean;
}

export interface OutlineItem {
  title: string;
  page?: number;
  children: OutlineItem[];
}

/** Engine: open documents with the OS PDF engine. */
export interface PdfEngine {
  /** `{ data }` is iOS only for now; Android rejects with `E_UNSUPPORTED`. Pages are 0-based everywhere. */
  open(source: { path: string } | { data: ArrayBuffer }, password?: string): Promise<PdfDocument>;
}

/** Blood core: works on every OS version, independent of the OS engine. Operates on whole files. */
export interface PdfCore {
  pageCount(pdf: ArrayBuffer): Promise<number>;
  /** 1-based page spec such as "1-3,5,8-". Returns the number of selected pages. */
  checkPageSpec(spec: string, totalPages: number): Promise<number>;
  select(pdf: ArrayBuffer, pageSpec: string): Promise<ArrayBuffer>;
  merge(pdfs: ArrayBuffer[]): Promise<ArrayBuffer>;
  /** Raw ASCII text; simple fonts only. */
  rawText(pdf: ArrayBuffer): Promise<string>;
}
