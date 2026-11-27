import SwiftUI
import UIKit
import WebKit

final class ExportedFile: Identifiable {
    let url: URL
    private let directory: URL
    init(url: URL, directory: URL) { self.url = url; self.directory = directory }
    deinit { try? FileManager.default.removeItem(at: directory) }
}

struct ExportPicker: UIViewControllerRepresentable {
    let file: ExportedFile
    let end: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(end: end) }

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let picker = UIDocumentPickerViewController(forExporting: [file.url], asCopy: true)
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ controller: UIDocumentPickerViewController, context: Context) {}

    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let end: () -> Void
        init(end: @escaping () -> Void) { self.end = end }
        func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { end() }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) { end() }
    }
}

struct Workbench: UIViewRepresentable {
    let entry: Environment
    @Binding var status: String?
    @Binding var export: ExportedFile?

    func makeCoordinator() -> Coordinator { Coordinator(status: $status, export: $export) }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = WKWebsiteDataStore(forIdentifier: entry.id)
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.navigationDelegate = context.coordinator
        view.uiDelegate = context.coordinator
        view.allowsBackForwardNavigationGestures = true
        view.load(URLRequest(url: entry.address))
        return view
    }

    func updateUIView(_ view: WKWebView, context: Context) {}

    static func dismantleUIView(_ view: WKWebView, coordinator: Coordinator) {
        view.stopLoading()
        view.navigationDelegate = nil
        view.uiDelegate = nil
        coordinator.close()
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate, WKDownloadDelegate {
        private let status: Binding<String?>
        private let export: Binding<ExportedFile?>
        private var downloads: [WKDownload: ExportedFile] = [:]
        private var valid = true

        init(status: Binding<String?>, export: Binding<ExportedFile?>) {
            self.status = status
            self.export = export
        }

        func close() {
            valid = false
            for download in downloads.keys { download.cancel { _ in } }
            downloads.removeAll()
        }

        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            let url = action.request.url
            if action.shouldPerformDownload, url?.scheme == "blob" || url.map(Addresses.allowed) == true {
                decisionHandler(.download)
            } else if url.map(Addresses.allowed) == true {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
            }
        }

        func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse, decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
            if response.isForMainFrame, let http = response.response as? HTTPURLResponse, http.statusCode >= 400 {
                status.wrappedValue = "工作台返回HTTP \(http.statusCode)"
                decisionHandler(.cancel)
            } else {
                let disposition = (response.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition")
                decisionHandler(!response.canShowMIMEType || disposition?.lowercased().hasPrefix("attachment") == true ? .download : .allow)
            }
        }

        func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                     for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
            if navigationAction.targetFrame == nil, navigationAction.request.url.map(Addresses.allowed) == true {
                webView.load(navigationAction.request)
            }
            return nil
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) { status.wrappedValue = nil }
        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { failed(error) }
        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { failed(error) }
        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { status.wrappedValue = "工作台页面已关闭" }

        private func failed(_ error: Error) {
            if (error as NSError).code != NSURLErrorCancelled { status.wrappedValue = "无法连接工作台" }
        }

        func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
            download.delegate = self
        }

        func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
            download.delegate = self
        }

        func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String,
                      completionHandler: @escaping (URL?) -> Void) {
            guard valid else { completionHandler(nil); return }
            let directory = FileManager.default.temporaryDirectory.appendingPathComponent("hive-download-" + UUID().uuidString)
            let leaf = suggestedFilename.split(whereSeparator: { $0 == "/" || $0 == "\\" }).last.map(String.init) ?? ""
            let safeName = String(leaf.filter { !$0.unicodeScalars.contains(where: CharacterSet.controlCharacters.contains) }.prefix(120))
            let name = ["", ".", ".."].contains(safeName) ? "HiveOS文件" : safeName
            do {
                try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: false)
                let file = ExportedFile(url: directory.appendingPathComponent(name), directory: directory)
                downloads[download] = file
                completionHandler(file.url)
            } catch {
                completionHandler(nil)
                status.wrappedValue = "无法暂存下载的文件"
            }
        }

        func downloadDidFinish(_ download: WKDownload) {
            if let file = downloads.removeValue(forKey: download), valid { export.wrappedValue = file }
        }

        func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
            downloads.removeValue(forKey: download)
            if valid { status.wrappedValue = "文件下载失败" }
        }
    }
}
