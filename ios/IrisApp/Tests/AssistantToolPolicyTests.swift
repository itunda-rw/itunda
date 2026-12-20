import XCTest
@testable import IrisApp

final class AssistantToolPolicyTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_700_000_000)

    func testRejectsUnknownTools() {
        let result = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: "payment.transfer", arguments: [:]),
            now: now
        )
        if case .denied = result { } else { XCTFail("Unknown tools must be denied.") }
    }

    func testRejectsMissingOrExtraArguments() {
        let missing = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: ["title": "Call"]),
            now: now
        )
        let extra = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                "title": "Call", "dueAt": "2099-01-01T00:00:00Z", "amount": "10"
            ]),
            now: now
        )
        if case .denied = missing { } else { XCTFail("Missing fields must be denied.") }
        if case .denied = extra { } else { XCTFail("Extra fields must be denied.") }
    }

    func testRejectsBlankAndOversizedTitles() {
        for title in ["  ", String(repeating: "x", count: 121)] {
            let result = AssistantToolPolicy.evaluate(
                AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                    "title": title, "dueAt": "2099-01-01T00:00:00Z"
                ]),
                now: now
            )
            if case .denied = result { } else { XCTFail("Invalid title must be denied.") }
        }
    }

    func testRejectsInvalidAndPastTimes() {
        for date in ["tomorrow", "2000-01-01T00:00:00Z"] {
            let result = AssistantToolPolicy.evaluate(
                AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                    "title": "Call", "dueAt": date
                ]),
                now: now
            )
            if case .denied = result { } else { XCTFail("Invalid or past time must be denied.") }
        }
    }

    func testValidReminderRequiresConfirmation() {
        let result = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                "title": "  Call home  ", "dueAt": "2099-01-01T00:00:00Z"
            ]),
            now: now
        )
        if case .requiresConfirmation(let action) = result {
            XCTAssertEqual(action.title, "Call home")
        } else {
            XCTFail("A valid reminder should be prepared, not executed.")
        }
    }
}
