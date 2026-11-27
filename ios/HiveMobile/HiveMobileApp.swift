import SwiftUI
import UIKit

@main
struct HiveMobileApp: App {
    @StateObject private var connections = Connections()

    var body: some Scene {
        WindowGroup { HomeView(connections: connections) }
    }
}

private struct Editor: Identifiable {
    let id = UUID()
    let old: Environment?
}

struct HomeView: View {
    @ObservedObject var connections: Connections
    @State private var managing = false
    @State private var editor: Editor?
    @State private var removing: Environment?
    @State private var status: String?
    @State private var retry = UUID()
    @State private var export: ExportedFile?

    var body: some View {
        NavigationStack {
            Group {
                if !managing, let entry = connections.active {
                    VStack(spacing: 0) {
                        if let status {
                            Button {
                                self.status = nil
                                retry = UUID()
                            } label: {
                                Text(status + "，轻点重试").font(.footnote)
                                    .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal).padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                            .background(.regularMaterial)
                        }
                        Workbench(entry: entry, status: $status, export: $export).id(entry.id.uuidString + retry.uuidString)
                    }
                    .navigationTitle(entry.name)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        Button("切换环境") {
                            managing = true
                            status = nil
                        }
                    }
                } else {
                    List {
                        if connections.entries.isEmpty {
                            Section {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text("连接HiveOS").font(.title2.bold())
                                    Text("添加团队提供的工作台地址。").foregroundStyle(.secondary)
                                }
                                .padding(.vertical, 14)
                            }
                        }
                        ForEach(connections.entries) { entry in
                            VStack(alignment: .leading, spacing: 7) {
                                Text(entry.name).font(.headline)
                                Text(entry.address.absoluteString).font(.footnote).foregroundStyle(.secondary)
                                HStack(spacing: 18) {
                                    Button("连接") { select(entry) }
                                    Button("编辑") { editor = Editor(old: entry) }
                                    Button("移除", role: .destructive) { removing = entry }
                                }.buttonStyle(.borderless)
                            }.padding(.vertical, 5)
                        }
                        Button("添加环境") { editor = Editor(old: nil) }
                    }
                    .navigationTitle("HiveMobile")
                    .toolbar {
                        if let active = connections.active {
                            Button("返回工作台") { select(active) }
                        }
                    }
                }
            }
        }
        .tint(Color(red: 0.18, green: 0.34, blue: 0.27))
        .sheet(item: $editor) { context in
            ConnectionEditor(old: context.old) { name, address in
                let entry = try connections.put(context.old, name: name, address: address)
                editor = nil
                select(entry)
            }
        }
        .sheet(item: $export, onDismiss: { export = nil }) { item in
            ExportPicker(file: item) { export = nil }
        }
        .confirmationDialog(
            removing.map { "移除\($0.name)？" } ?? "移除环境？",
            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
            titleVisibility: .visible,
            presenting: removing
        ) { entry in
            Button("移除", role: .destructive) { connections.remove(entry); removing = nil }
        } message: { _ in
            Text("这会移除该环境在这台设备上的登录状态。")
        }
    }

    private func select(_ entry: Environment) {
        status = nil
        connections.choose(entry)
        managing = false
        connections.retryRemovals()
    }
}

private struct ConnectionEditor: View {
    var old: Environment?
    var save: (String, String) throws -> Void
    @SwiftUI.Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var address: String
    @State private var error: String?

    init(old: Environment?, save: @escaping (String, String) throws -> Void) {
        self.old = old
        self.save = save
        _name = State(initialValue: old?.name ?? "")
        _address = State(initialValue: old?.address.absoluteString ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("环境名称", text: $name)
                HStack {
                    TextField("https://hive.example.com/", text: $address)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .accessibilityLabel("工作台地址")
                    if !address.isEmpty {
                        Button { address = "" } label: { Image(systemName: "xmark.circle.fill") }
                            .buttonStyle(.borderless).accessibilityLabel("清空地址")
                    }
                }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .navigationTitle(old == nil ? "添加环境" : "编辑环境")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存并连接") {
                        do { try save(name, address) }
                        catch { self.error = error.localizedDescription }
                    }
                }
            }
        }
    }
}
