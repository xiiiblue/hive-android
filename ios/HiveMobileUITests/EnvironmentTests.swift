import XCTest

@MainActor
final class EnvironmentTests: XCTestCase {
    private let app = XCUIApplication()
    private let fixture = "http://localhost:18765"

    override func setUpWithError() throws { continueAfterFailure = false }

    func testEnvironmentIsolationAndDownload() {
        app.launch()
        add("Alpha", address: fixture + "/alpha")
        expect("Session none")
        app.buttons["Sign in alpha"].tap()
        expect("Session alpha")

        switchEnvironments()
        add("Beta", address: fixture + "/beta/m/")
        expect("Session none")
        app.buttons["Sign in beta"].tap()
        expect("Session beta")

        switchEnvironments()
        app.buttons.matching(identifier: "连接").firstMatch.tap()
        expect("Session alpha")
        app.terminate()
        app.launch()
        expect("Session alpha")

        app.buttons["Download sample"].tap()
        let save = app.buttons.matching(NSPredicate(format: "label IN %@", ["Save", "存储", "保存"])).firstMatch
        let cancel = app.buttons.matching(NSPredicate(format: "label IN %@", ["Cancel", "取消"])).firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 12), app.debugDescription)
        if save.isEnabled { save.tap() } else { cancel.tap() }
        XCTAssertTrue(app.buttons["切换环境"].waitForExistence(timeout: 10))

        switchEnvironments()
        app.buttons.matching(identifier: "编辑").firstMatch.tap()
        let input = app.textFields["工作台地址"]
        app.buttons["清空地址"].tap()
        input.tap()
        input.typeText(fixture + "/gamma")
        app.buttons["保存并连接"].tap()
        expect("Site gamma")
        expect("Session none")
    }

    private func add(_ name: String, address: String) {
        let add = app.buttons["添加环境"]
        XCTAssertTrue(add.waitForExistence(timeout: 10))
        add.tap()
        let field = app.textFields["环境名称"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText(name)
        let url = app.textFields["工作台地址"]
        url.tap()
        url.typeText(address)
        app.buttons["保存并连接"].tap()
    }

    private func switchEnvironments() {
        XCTAssertTrue(app.buttons["切换环境"].waitForExistence(timeout: 10))
        app.buttons["切换环境"].tap()
    }

    private func expect(_ label: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(app.staticTexts[label].waitForExistence(timeout: 12), "Missing \(label)", file: file, line: line)
    }
}
