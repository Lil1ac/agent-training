package com.agent.training.lab.common.runtime.student;

import com.agent.training.lab.common.runtime.NodeCapabilities.Message;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationTest {
    private final List<Message> current = List.of(new Message("system", "导师"), new Message("system", "简明"),
            new Message("user", "本轮"));
    private final Conversation.Pair newest = new Conversation.Pair("新问题", "新回答");

    @Test
    void onlyTheMostRecentFourWholePairsGoBetweenInstructionsAndCurrentTurn() {
        var history = IntStream.range(0, 6).mapToObj(i -> new Conversation.Pair("q" + i, "a" + i)).toList();
        assertThat(Conversation.withHistory(history, current, 0)).isEqualTo(current);
        assertThat(Conversation.withHistory(history, current, 1)).extracting(Message::content)
                .containsExactly("导师", "简明", "q0", "a0", "本轮");
        assertThat(Conversation.withHistory(history, current, 4)).extracting(Message::content).containsExactly(
                "导师", "简明", "q3", "a3", "q2", "a2", "q1", "a1", "q0", "a0", "本轮");
    }

    @Test
    void overBudgetPairsAreNeverSplitOrSkippedToInjectOlderMemory() {
        var huge = new Conversation.Pair("x".repeat(8000), "y".repeat(8000));
        var mixed = List.of(newest, huge, new Conversation.Pair("不应出现", "旧回答"));
        assertThat(Conversation.withHistory(mixed, current, 4)).containsExactly(current.get(0), current.get(1),
                new Message("user", "新问题"), new Message("assistant", "新回答"), current.get(2));
        var largeCurrent = List.of(new Message("user", "x".repeat(63999)));
        assertThat(Conversation.withHistory(mixed, largeCurrent, 4)).isEqualTo(largeCurrent);
        var manyMessages = IntStream.range(0, 15).mapToObj(i -> new Message("user", "q" + i)).toList();
        assertThat(Conversation.withHistory(mixed, manyMessages, 4)).isEqualTo(manyMessages);
    }
}
