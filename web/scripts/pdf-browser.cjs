// Rspack resolves import.meta.url to the build machine's path. This Node-only PDF.js
// canvas fallback is unreachable in browsers, so give it a deterministic package URL.
module.exports = function pdfBrowserSource(source) {
  return source.replaceAll('.createRequire(import.meta.url)', '.createRequire("file:///pdfjs-dist/build/pdf.mjs")')
}
