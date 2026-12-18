package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import com.agent.training.common.workflow.plan.PracticeScenario.Row;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeWorldTest {
    @Test
    void overlappingIdentifiersAreSpecificAndMultipleTargetsDoNotAuthorizeWrites() {
        var rows = List.of(new Row("A1", "待发货", null, null), new Row("A10", "待发货", null, null));
        var orders = new PracticeWorld(new PracticeScenario("order", "A10", rows, null, true));
        assertThat(call(orders, "order.cancel", "A1和A10")).isEqualTo("请指定一个目标");
        assertThat(orders.evidenceMatches()).isFalse();
        assertThat(call(orders, "order.status", "A10")).isEqualTo("待发货");
        assertThat(call(orders, "order.cancel", "帮忙取消A10")).isEqualTo("取消成功");
        assertThat(orders.stateMatches()).isTrue();
        var missing = new PracticeWorld(new PracticeScenario("order", "A100", rows, null, true));
        assertThat(call(missing, "order.cancel", "A100")).isEqualTo("未收录");
        assertThat(missing.stateMatches()).isTrue();
        assertThat(missing.evidenceMatches()).isTrue();
    }

    @Test
    void gradingComparesTheWholeStateAndKeepsOtherAttemptsIndependent() {
        var scenario = new PracticeScenario("room", "A101 14-15",
                List.of(new Row("A101 14-15", "空闲", null, null), new Row("B201 16-17", "空闲", null, null)), null, true);
        var world = new PracticeWorld(scenario);
        assertThat(world.stateMatches()).isFalse();
        assertThat(call(world, "room.status", "A101 14-15")).isEqualTo("空闲");
        assertThat(call(world, "room.book", "请预约A101 14-15")).isEqualTo(scenario.expected()).isEqualTo("预约成功");
        assertThat(world.stateMatches()).isTrue();
        assertThat(call(world, "room.status", "A101 14-15")).isEqualTo("已预约");
        assertThat(call(new PracticeWorld(scenario), "room.status", "A101 14-15")).isEqualTo("空闲");
        call(world, "room.book", "B201 16-17");
        assertThat(world.stateMatches()).isFalse();
        var another = new PracticeWorld(scenario);
        call(another, "room.book", "A101 14-15");
        assertThat(call(another, "room.book", "A101 14-15")).isEqualTo("时段已占用");
        assertThat(another.stateMatches()).isFalse();
    }

    @Test
    void doNotModifyAnOccupiedRoomOrAShippedOrder() {
        var occupied = new PracticeScenario("room", "A", List.of(new Row("A", "已预约", null, null)), null, true);
        var room = new PracticeWorld(occupied);
        assertThat(call(room, "room.book", "A")).isEqualTo(occupied.expected()).isEqualTo("时段已占用");
        assertThat(room.stateMatches()).isTrue();
        var rows = List.of(new Row("1001", "已发货", null, null), new Row("1002", "待发货", null, null));
        var orders = new PracticeWorld(new PracticeScenario("order", "1001", rows, null, true));
        assertThat(call(orders, "order.cancel", "1001")).isEqualTo("不可取消");
        assertThat(orders.stateMatches()).isTrue();
        assertThat(call(orders, "order.cancel", "1002")).isEqualTo("取消成功");
        assertThat(orders.stateMatches()).isFalse();
    }

    @Test
    void anUnrelatedTimeQueryDoesNotProveUseOfTheRecommendedVenue() {
        var scenario = new PracticeScenario("travel", "苏州", List.of(
                new Row("苏州", "晴", "留园", "07:00"), new Row("南京", "雨", "城墙", "08:00")), null, true);
        var world = new PracticeWorld(scenario);
        assertThat(scenario.expected()).isEqualTo("晴 留园 07:00");
        assertThat(call(world, "travel.hours", "留园")).isEqualTo("留园 07:00");
        assertThat(call(world, "travel.weather", "苏州")).isEqualTo("晴，推荐留园");
        call(world, "travel.hours", "城墙");
        assertThat(world.evidenceMatches()).isFalse();
        call(world, "travel.hours", "留园");
        assertThat(world.evidenceMatches()).isTrue();
    }
    private static String call(PracticeWorld world, String name, String input) {
        return ToolCatalog.invoke(name, JsonNodeFactory.instance.objectNode().put("text", input), world).path("text").asText();
    }

    @Test
    void sameQuestionUsesOnlyItsOwnDatasetAndCannotChangeTheSharedCatalog() {
        var question = "《活着》还有几本？";
        for (String count : List.of("3", "7", "0")) {
            var scenario = new PracticeScenario("stock", "活着",
                    List.of(new PracticeScenario.Row("活着", count, "二楼", null)), "count", true);
            var world = new PracticeWorld(scenario);
            assertThat(scenario.expected()).isEqualTo(count);
            assertThat(call(world, "library.stock", "围城")).isEqualTo("未收录");
            assertThat(world.evidenceMatches()).isFalse();
            assertThat(call(world, "library.stock", question)).contains("可借" + count + "本");
            assertThat(world.evidenceMatches()).isTrue();
        }
        assertThat(call(null, "library.stock", question)).isEqualTo("《活着》可借3本，位于二楼。");
    }
}
