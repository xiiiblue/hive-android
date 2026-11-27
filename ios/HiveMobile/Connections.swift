import Foundation
import Combine
import WebKit

struct Environment: Identifiable, Codable, Equatable {
    let id: UUID
    let name: String
    let address: URL
}

enum Addresses {
    static func allowed(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased(), let host = url.host?.lowercased(),
              !host.isEmpty, url.user == nil, url.password == nil,
              url.port.map({ (1...65535).contains($0) }) ?? true else { return false }
        if scheme == "https" { return true }
        #if DEBUG
        return scheme == "http" && ["localhost", "127.0.0.1"].contains(host)
        #else
        return false
        #endif
    }

    static func mobile(_ input: String) throws -> URL {
        let value = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: value.contains("://") ? value : "https://\(value)"),
              allowed(url), var parts = URLComponents(url: url.standardized, resolvingAgainstBaseURL: false),
              parts.query == nil, parts.fragment == nil else { throw ConnectionError.invalidAddress }
        parts.scheme = parts.scheme?.lowercased()
        parts.host = parts.host?.lowercased()
        if (parts.scheme == "https" && parts.port == 443) || (parts.scheme == "http" && parts.port == 80) { parts.port = nil }
        var segments = parts.percentEncodedPath.split(separator: "/").map(String.init)
        let mobileRoutes = ["conversations", "records", "skills", "me", "settings", "tools"]
        if let index = segments.lastIndex(of: "m"),
           index == segments.count - 1 || mobileRoutes.contains(segments[index + 1]) {
            segments.removeSubrange(index...)
        }
        parts.percentEncodedPath = "/" + (segments + ["m"]).joined(separator: "/") + "/"
        guard let mobile = parts.url else { throw ConnectionError.invalidAddress }
        return mobile
    }
}

enum ConnectionError: LocalizedError {
    case invalidAddress, invalidName, duplicate

    var errorDescription: String? {
        switch self {
        case .invalidAddress: return "请输入有效的HiveOS工作台HTTPS地址。"
        case .invalidName: return "请输入1至60个字符的环境名称。"
        case .duplicate: return "已经添加了这个环境。"
        }
    }
}

@MainActor
final class Connections: ObservableObject {
    @Published private(set) var entries: [Environment] = []
    @Published private(set) var activeId: UUID?
    private let defaults: UserDefaults
    private var pendingRemovals: Set<UUID> = []

    var active: Environment? { entries.first { $0.id == activeId } }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let data = defaults.data(forKey: "environments") {
            entries = (try? JSONDecoder().decode([Environment].self, from: data)) ?? []
            entries = entries.filter { Addresses.allowed($0.address) }
        }
        activeId = defaults.string(forKey: "activeEnvironment").flatMap(UUID.init(uuidString:))
        pendingRemovals = Set((defaults.stringArray(forKey: "retiredProfiles") ?? []).compactMap(UUID.init(uuidString:)))
        retryRemovals()
    }

    func choose(_ entry: Environment) {
        activeId = entry.id
        persist()
    }

    func put(_ old: Environment?, name: String, address: String) throws -> Environment {
        let label = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !label.isEmpty, label.count <= 60 else { throw ConnectionError.invalidName }
        let url = try Addresses.mobile(address)
        guard !entries.contains(where: { $0.id != old?.id && $0.address == url }) else { throw ConnectionError.duplicate }
        let id = old.flatMap { $0.address == url ? $0.id : nil } ?? UUID()
        let entry = Environment(id: id, name: label, address: url)
        if let old, let index = entries.firstIndex(where: { $0.id == old.id }) {
            entries[index] = entry
            if old.id != id { retire(old.id) }
        } else {
            entries.append(entry)
        }
        choose(entry)
        return entry
    }

    func remove(_ entry: Environment) {
        entries.removeAll { $0.id == entry.id }
        if activeId == entry.id { activeId = entries.first?.id }
        retire(entry.id)
        persist()
    }

    func retryRemovals() {
        for id in pendingRemovals {
            WKWebsiteDataStore.remove(forIdentifier: id) { [weak self] error in
                guard error == nil, let self else { return }
                self.pendingRemovals.remove(id)
                self.persistRemovals()
            }
        }
    }

    private func retire(_ id: UUID) {
        pendingRemovals.insert(id)
        persistRemovals()
        retryRemovals()
    }

    private func persistRemovals() {
        defaults.set(pendingRemovals.map(\.uuidString), forKey: "retiredProfiles")
    }

    private func persist() {
        if let data = try? JSONEncoder().encode(entries) { defaults.set(data, forKey: "environments") }
        defaults.set(activeId?.uuidString, forKey: "activeEnvironment")
    }
}
