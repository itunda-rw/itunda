import XCTest
import LiteRTLM
@testable import IrisLiteRTiOSSpike

final class LiteRtLmSpikeTests: XCTestCase {
    func testMapsEveryIrisRoleToLiteRTLMRole() {
        XCTAssertEqual(LiteRtLmSpike.runtimeRole(for: .system), .system)
        XCTAssertEqual(LiteRtLmSpike.runtimeRole(for: .user), .user)
        XCTAssertEqual(LiteRtLmSpike.runtimeRole(for: .assistant), .model)
        XCTAssertEqual(LiteRtLmSpike.runtimeRole(for: .tool), .tool)
    }

    func testMapsMessageContentAndRole() {
        let source = SpikeConversationMessage(role: .assistant, content: "Prior answer")
        let mapped = LiteRtLmSpike.makeRuntimeMessage(source)

        XCTAssertEqual(mapped.role, .model)
        XCTAssertEqual(mapped.toString, "Prior answer")
    }

    func testAcceptsValidRequestWithHistoryAndFinalUserTurn() throws {
        let request = SpikeGenerationRequest(messages: [
            .init(role: .system, content: "Be helpful."),
            .init(role: .user, content: "Earlier question"),
            .init(role: .assistant, content: "Earlier answer"),
            .init(role: .user, content: "Current question")
        ])

        XCTAssertNoThrow(try LiteRtLmSpike.validate(request))
    }

    func testRejectsEmptyRequest() {
        let request = SpikeGenerationRequest(messages: [])
        XCTAssertThrowsError(try LiteRtLmSpike.validate(request))
    }

    func testRejectsMoreThan64Messages() {
        var messages = (0..<64).map { _ in
            SpikeConversationMessage(role: .assistant, content: "History")
        }
        messages.append(.init(role: .user, content: "Current"))
        XCTAssertThrowsError(try LiteRtLmSpike.validate(.init(messages: messages)))
    }

    func testRequiresFinalMessageToBeUser() {
        let request = SpikeGenerationRequest(messages: [
            .init(role: .user, content: "Question"),
            .init(role: .assistant, content: "Not a user turn")
        ])
        XCTAssertThrowsError(try LiteRtLmSpike.validate(request))
    }

    func testRejectsBlankMessage() {
        let request = SpikeGenerationRequest(messages: [
            .init(role: .user, content: "  \n ")
        ])
        XCTAssertThrowsError(try LiteRtLmSpike.validate(request))
    }

    func testRejectsMessageOver16KUTF16CodeUnits() {
        let request = SpikeGenerationRequest(messages: [
            .init(role: .user, content: String(repeating: "x", count: 16_001))
        ])
        XCTAssertThrowsError(try LiteRtLmSpike.validate(request))
    }

    func testRejectsConversationOver64KUTF16CodeUnits() {
        let messages = (0..<5).map { _ in
            SpikeConversationMessage(role: .assistant, content: String(repeating: "x", count: 13_000))
        } + [.init(role: .user, content: "Current")]
        XCTAssertThrowsError(try LiteRtLmSpike.validate(.init(messages: messages)))
    }

    func testRejectsInvalidGenerationOptions() {
        let messages = [SpikeConversationMessage(role: .user, content: "Question")]
        XCTAssertThrowsError(try LiteRtLmSpike.validate(.init(
            messages: messages,
            options: .init(temperature: .nan)
        )))
        XCTAssertThrowsError(try LiteRtLmSpike.validate(.init(
            messages: messages,
            options: .init(topP: 1.1)
        )))
        XCTAssertThrowsError(try LiteRtLmSpike.validate(.init(
            messages: messages,
            options: .init(maxOutputTokens: 2_049)
        )))
    }

    func testAcceptsInclusiveGenerationOptionBounds() throws {
        let request = SpikeGenerationRequest(
            messages: [.init(role: .user, content: "Question")],
            options: .init(temperature: 2, topP: 1, maxOutputTokens: 2_048)
        )
        XCTAssertNoThrow(try LiteRtLmSpike.validate(request))
    }
}
