package rw.itunda.jason

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickKoTest {
    @Test fun events() {
        assertEquals(Quick.Event("에릭 회의", "tomorrow", LocalTime.of(15, 0)), quick("내일 3시 에릭 회의"))
        assertEquals(Quick.Event("치과", "tomorrow", LocalTime.of(15, 0)), quick("내일 3시에 치과 일정 추가해줘"))
        assertEquals(Quick.Event("엄마 생신", "dayafter", LocalTime.of(18, 30)), quick("모레 저녁 6시 반 엄마 생신 캘린더에 넣어줘"))
        assertEquals(Quick.Event("약 먹기", "", LocalTime.of(21, 0)), quick("밤 9시에 약 먹으라고 알려줘"))
    }

    @Test fun todos() {
        assertEquals(Quick.AddTask("우유 사기"), quick("우유 사기 할 일에 추가해줘"))
        assertEquals(Quick.AddTask("우유 사기"), quick("할 일 추가: 우유 사기"))
        assertEquals(Quick.Tasks, quick("할 일 뭐야?"))
        assertEquals(Quick.Done("우유 사기"), quick("우유 사기 다 했어"))
        assertEquals(Quick.Done("우유 사기"), quick("우유 사기 할 일에서 지워줘"))
    }

    @Test fun days() {
        assertEquals(Quick.Today, quick("오늘 뭐 있어?"))
        assertEquals(Quick.Tomorrow, quick("내일 일정 보여줘"))
        assertEquals(Quick.Week, quick("이번 주 일정 알려줘"))
    }

    @Test fun alarmsAndSettings() {
        assertEquals(Quick.Alarm(7, 0), quick("7시에 깨워줘"))
        assertEquals(Quick.Alarm(19, 30), quick("저녁 7시 반 알람 맞춰줘"))
        assertNull(quick("7시 알람"))
        assertEquals(Quick.Briefing(true, LocalTime.of(6, 30)), quick("아침 브리핑 6시 반으로 해줘"))
        assertEquals(Quick.Reminders(false), quick("알림 꺼줘"))
        assertEquals(Quick.Lead(30), quick("일정 30분 전에 알려줘"))
        assertEquals(Quick.Remember("나 매운 거 못 먹어"), quick("나 매운 거 못 먹어 기억해줘"))
        assertEquals(Quick.Help, quick("뭐 할 수 있어?"))
    }

    @Test fun calls() {
        assertEquals(Quick.Alarm(7, 0, "tomorrow"), quick("내일 7시에 깨워줘"))
        assertEquals(Quick.Alarm(21, 0, "", "약 먹기"), quick("밤 9시에 약 먹으라고 전화해 줘"))
        assertEquals(Quick.CallIn(1), quick("1분 뒤에 전화해 줘"))
        assertEquals(Quick.Calls, quick("알람 뭐 있어?"))
        assertEquals(Quick.CancelCalls, quick("알람 취소해 줘"))
        assertEquals(Quick.CallBefore(true), quick("일정 전에 전화해 줘"))
        assertEquals(Quick.CallBefore(false), quick("일정 전에 전화하지 마"))
        assertNull(quick("친구한테 전화해야 하는데 귀찮아"))
    }

    @Test fun changes() {
        assertEquals(Quick.Cancel("치과", "tomorrow"), quick("내일 치과 취소해 줘"))
        assertEquals(Quick.Move("치과", "", "", LocalTime.of(16, 0)), quick("치과 4시로 옮겨줘"))
        assertEquals(Quick.Move("치과", "tomorrow", "friday", null), quick("내일 치과를 금요일로 미뤄줘"))
        assertEquals(Quick.CancelCalls, quick("알람 취소해 줘"))
        assertEquals(Quick.Alarm(7, 0, daily = true), quick("매일 7시에 깨워줘"))
        assertEquals(Quick.Alarm(21, 0, about = "약 먹기", daily = true), quick("매일 밤 9시에 약 먹으라고 전화해 줘"))
        assertNull(quick("매일 운동해야 하는데 힘들다"))
    }

    @Test fun smallTalkStaysSmallTalk() {
        assertNull(quick("오늘 너무 피곤해"))
        assertNull(quick("내일 면접이 있어서 떨려"))
        assertNull(quick("내일 3시 회의 취소됐어"))
        assertNull(quick("영화 추천해줘"))
    }
}
