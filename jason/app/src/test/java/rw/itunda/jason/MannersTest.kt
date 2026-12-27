package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class MannersTest {
    private val now = LocalDateTime.of(2026, 12, 28, 14, 0)
    private val dentist = Event("치과", now.plusMinutes(60), now.plusMinutes(90))

    @Test fun picksUpAndMentionsWhatIsSoon() {
        assertEquals("여보세요? 응, 나야.", greetingText(now, emptyList(), korean = true))
        assertEquals("여보세요? 응, 나야. 참, 오후 3시에 치과 있는 거 알지?", greetingText(now, listOf(dentist), korean = true))
    }

    @Test fun answersWhatIsNext() {
        assertEquals("다음은 치과, 오후 3시야. 오후 2시 20분에 나가면 돼.", nextText(now, listOf(dentist), korean = true) { 40 })
        assertEquals("Nothing in the next day.", nextText(now, emptyList(), korean = false))
        assertEquals(Quick.Next, quick("다음 일정 뭐야?"))
        assertEquals(Quick.Next, quick("What's next?"))
    }

    @Test fun breaksASilenceWithSomethingReal() {
        assertEquals("듣고 있어. 참, '우유 사기' 아직 남았더라.", lullText(now, emptyList(), listOf("우유 사기"), korean = true))
    }
}
