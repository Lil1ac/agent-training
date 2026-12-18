package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.student.GradingUsage.Observed;
import com.agent.training.resource.client.PracticeDataClient.Receipt;
import com.agent.training.task.dto.GenericGradingConfig.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;
import static org.assertj.core.api.Assertions.assertThat;

class PracticeLiveJudgeTest {
    @Test
    void paperIgnoresSentencePeriodButRejectsPrefixesAndAmbiguousIdentifiers() {
        var json = new ObjectMapper();
        var rule = new Check("result", "论文题名", CheckType.LIVE_RESULT, "answer", null, OutputFormat.TEXT, null,
                json.valueToTree("paper.title"), null, null, null, null, null);
        var answer = json.createObjectNode().put("answer", "A study");
        var title = new Observed("10.1038/abc.v1", new Receipt("paper.title", "10.1038/abc.v1", List.of(),
                "A study", null, null, "Crossref", "now", null, 0));
        for (String q : List.of("请查 10.1038/ABC.V1。", "DOI 10.1038/abc.v1.", "https://doi.org/10.1038/abc.v1")) {
            var test = new Case("找题名", Map.of("question", q), List.of(rule));
            assertThat(PracticeLiveJudge.assess(test, rule, answer, List.of(title)))
                    .allMatch(c -> c.status() == Status.PASSED);
        }
        for (String q : List.of("10.1038/abc.v1.a", "10.1038/abc.v10", "10.1038/abc.v1 和 10.1038/other", "无编号")) {
            var test = new Case("找题名", Map.of("question", q), List.of(rule));
            assertThat(PracticeLiveJudge.assess(test, rule, answer, List.of(title)))
                    .anyMatch(c -> c.status() == Status.FAILED);
        }
    }

    @Test
    void forecastMustUseTheCoordinateReturnedByThisLocationQuery() {
        var json = new ObjectMapper();
        var rule = new Check("result","查询天气",CheckType.LIVE_RESULT,"answer",null,OutputFormat.TEXT,null,
                json.valueToTree("geo.weather"),null,null,null,null,null);
        var test = new Case("明日",Map.of("question","杭州天气"),List.of(rule));
        var answer = json.createObjectNode().put("answer","多云");
        var point = new Observed("杭州",new Receipt("geo.locate","杭州",List.of("杭州"),"30.29,120.16",
                null,null,"位置","now",null,0));
        var sky = new Observed("30.29,120.16",new Receipt("geo.weather","30.29,120.16",List.of(),"多云",
                null,null,"预报","now","tomorrow",0));
        var other = new Observed("31.3,120.1",new Receipt("geo.weather","31.3,120.1",List.of(),"多云",
                null,null,"预报","now","tomorrow",0));
        assertThat(PracticeLiveJudge.assess(test,rule,answer,List.of(point,sky))).allMatch(c -> c.status()==Status.PASSED);
        for (var calls : List.of(List.of(point,other),List.of(sky,point),List.of(point),List.of(point,sky,sky))) {
            assertThat(PracticeLiveJudge.assess(test,rule,answer,calls)).anyMatch(c -> c.status()==Status.FAILED);
        }
    }

    @Test
    void unrelatedQueryCannotTurnKnownCityIntoMissingForecast() {
        var json = new ObjectMapper();
        var rule = new Check("result","实时结果",CheckType.LIVE_RESULT,"answer",null,OutputFormat.TEXT,null,
                json.valueToTree("travel.plan"),null,null,null,null,null);
        var miss = new Observed("西湖",new Receipt("travel.weather","",List.of("杭州"),"未收录",
                null,null,"预报","now",null,0));
        var answer = json.createObjectNode().put("answer","未收录");
        var known = new Case("出行",Map.of("question","杭州西湖明天"),List.of(rule));
        var unknown = new Case("出行",Map.of("question","西湖明天"),List.of(rule));
        assertThat(PracticeLiveJudge.assess(known,rule,answer,List.of(miss))).anyMatch(c -> c.status()==Status.FAILED);
        assertThat(PracticeLiveJudge.assess(unknown,rule,answer,List.of(miss))).allMatch(c -> c.status()==Status.PASSED);
    }

    @Test
    void requiresMatchingCityAndUsesThisRunsWeatherAndHoursExactlyOnce(){
        var json=new ObjectMapper();
        var rule=new Check("result","实时结果",CheckType.LIVE_RESULT,"answer",null,OutputFormat.TEXT,null,
                json.valueToTree("travel.plan"),null,null,null,null,null);
        var test=new Case("出行", Map.of("question","杭州行程"), List.of(rule));
        var answer=json.createObjectNode().put("answer","中雨 博物馆 09:30");
        var weather=new Observed("杭州",new Receipt("travel.weather","杭州",List.of("杭州"),"中雨，推荐博物馆",
                "中雨","博物馆","预报","now","tomorrow",4));
        var venue=new Observed("博物馆",new Receipt("travel.hours","博物馆",List.of("博物馆"),"博物馆 09:30",
                null,"博物馆","场馆","now",null,3));
        assertThat(PracticeLiveJudge.assess(test,rule,answer,List.of(weather,venue))).allMatch(c->c.status()==Status.PASSED);
        assertThat(PracticeLiveJudge.assess(test,rule,answer,List.of(weather))).anyMatch(c->c.status()==Status.FAILED);
        var other=new Case("出行",Map.of("question","上海行程"),List.of(rule));
        assertThat(PracticeLiveJudge.assess(other,rule,answer,List.of(weather,venue))).anyMatch(c->c.status()==Status.FAILED);
        answer.put("answer","晴 中雨 博物馆 09:30");
        assertThat(PracticeLiveJudge.assess(test,rule,answer,List.of(weather,venue))).anyMatch(c->c.status()==Status.FAILED);
    }
}
