package com.agent.training.resource.practice;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.PracticeDataClient.Query;
import com.agent.training.resource.client.PracticeDataClient.Receipt;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 学生只能查询公开数据。数据服务不接收学生提供的 URL、SQL 或正则表达式。 */
@Service
@RequiredArgsConstructor
public class PracticeCatalog {
    private final JdbcTemplate db;
    private final PublicPracticeQueries publicQueries;
    private static final Set<String> SOURCES = Set.of("campus.rules", "library.stock", "library.policy",
            "travel.weather", "travel.hours");
    private static final String LABEL = "平台教学数据";
    public record Edit(String tool, String subject, String aliases, String content, boolean enabled, long revision) {}
    public record Row(Edit entry, String updatedAt, boolean editable) {}
    private record Match(String subject, String aliases, String content, long revision, boolean matched) {}

    public List<Row> entries(RequestIdentity actor) {
        var user = actor.self(null);
        if (!actor.isTeacher()) throw new BusinessException(403, "仅教师可以维护教学数据");
        return db.query("""
                SELECT tool,subject,aliases,content,enabled,revision,updated_at,editor_id FROM resource_practice_entry
                ORDER BY tool,subject
                """, (rs,i) -> {
            var editor = rs.getObject("editor_id", UUID.class);
            var row = new Edit(rs.getString("tool"), rs.getString("subject"), rs.getString("aliases"),
                    rs.getString("content"), rs.getBoolean("enabled"), rs.getLong("revision"));
            return new Row(row, rs.getTimestamp("updated_at").toInstant().toString(),
                    editor == null || editor.equals(user) || actor.isAdmin());
        });
    }

    public long save(RequestIdentity actor, Edit row) {
        var id = actor.self(null);
        if (!actor.isTeacher()) throw new BusinessException(403, "仅教师可以维护教学数据");
        require(row != null && row.tool()!=null && SOURCES.contains(row.tool()) && row.revision()>=0, "数据源无效");
        require(valid(row.subject(), 100) && valid(row.aliases(), 500) && valid(row.content(), 2000),
                "名称、匹配词和内容不能为空或超长");
        var terms = Arrays.stream(row.aliases().split("[|]", -1)).map(String::strip).distinct().toList();
        require(terms.size()<=20 && terms.stream().allMatch(t -> valid(t, 100)), "请用 | 分隔 1 到 20 个匹配词");
        if ("travel.weather".equals(row.tool())) {
            require(WeatherSource.supported(row.subject()) && row.content().length()<=100, "请使用已配置坐标的城市和有效场馆名");
            if (row.enabled()) require(Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM resource_practice_entry WHERE tool='travel.hours' AND subject=? AND enabled)
                    """, Boolean.class, row.content())), "请先录入场馆开放时间");
        }
        if ("travel.hours".equals(row.tool())) require(row.content().matches("([01][0-9]|2[0-3]):[0-5][0-9]"), "请填写 24 小时制开放时间");
        if (row.tool().startsWith("travel.") || "library.stock".equals(row.tool()))
            require(terms.equals(List.of(row.subject())), "城市、场馆和馆藏使用名称精确匹配");
        String aliases = String.join("|",terms);
        // 教师首次编辑公共初始记录后成为维护人，其他教师可查阅，只有管理员可跨维护人更新。
        int count = row.revision()==0 ? db.update("""
                INSERT INTO resource_practice_entry(tool,subject,aliases,content,enabled,editor_id)
                VALUES(?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """, row.tool(), row.subject(), aliases, row.content(), row.enabled(), id) : db.update("""
                UPDATE resource_practice_entry SET aliases=?,content=?,enabled=?,editor_id=coalesce(editor_id,?),
                     revision=revision+1,updated_at=now()
                 WHERE tool=? AND subject=? AND revision=? AND (editor_id IS NULL OR editor_id=? OR ?)
                """, aliases,row.content(),row.enabled(),id,row.tool(),row.subject(),row.revision(),id,actor.isAdmin());
        if(count!=1) throw new BusinessException(409,"记录已更新或归其他教师维护，请刷新后核对");
        return row.revision()+1;
    }

    public Receipt lookup(Query input) {
        require(input!=null && input.tool()!=null && (SOURCES.contains(input.tool()) || PublicPracticeQueries.supports(input.tool()))
                && valid(input.text(), 8192),
                "查询工具或输入无效");
        String key = input.tool();
        String text = input.text().strip();
        if (PublicPracticeQueries.supports(key)) return publicQueries.lookup(key,text);
        if ("library.stock".equals(key) && text.contains("《") && text.lastIndexOf('》')>text.indexOf('《'))
            text = text.substring(text.indexOf('《')+1, text.indexOf('》', text.indexOf('《')+1));
        // 关键词按长度优先，在同一 SELECT 中读取匹配项和修订号。SQL 只把输入当作字面量。
        // 天气工具允许只传城市。未命中时附带同一快照的有效城市词，防止用无关词代替已收录的城市。
        boolean city = "travel.weather".equals(key);
        var matches = db.query("""
                WITH entries AS (
                    SELECT subject,aliases,content,revision,keyword,
                           CASE WHEN ? THEN ?=keyword ELSE strpos(?,keyword)>0 END AS matched
                    FROM resource_practice_entry
                    CROSS JOIN LATERAL unnest(string_to_array(aliases,'|')) AS keyword
                    WHERE tool=? AND enabled
                )
                SELECT subject,aliases,content,revision,matched FROM entries WHERE matched OR ?
                 ORDER BY matched DESC, length(keyword) DESC, subject LIMIT ?
                """, (rs,i) -> new Match(rs.getString(1),rs.getString(2),rs.getString(3),rs.getLong(4),rs.getBoolean(5)),
                "library.stock".equals(key) && input.text().contains("《"), text, text, key, city, city ? null : 1);
        if (matches.isEmpty() || !matches.get(0).matched()) {
            var known = matches.stream().flatMap(row -> Arrays.stream(row.aliases().split("[|]"))).distinct().toList();
            return new Receipt(key,"",known,"未收录",null,null,LABEL,Instant.now().toString(),null,0);
        }
        var row=matches.get(0);
        var terms=List.of(row.aliases().split("[|]"));
        if ("travel.weather".equals(key)) {
            var forecast = publicQueries.cityWeather(row.subject());
            return new Receipt(key, row.subject(), terms, forecast.text() + "，推荐" + row.content(),
                    forecast.text(), row.content(), forecast.provider() + " · 场馆推荐来自" + LABEL,
                    forecast.observedAt(), forecast.targetDate(), row.revision());
        }
        boolean hours="travel.hours".equals(key);
        return new Receipt(key,row.subject(),terms,hours?row.subject()+" "+row.content():row.content(),null,
                hours?row.subject():null,LABEL,Instant.now().toString(),null,row.revision());
    }

    private static boolean valid(String text,int max) {
        return text!=null && !text.isBlank() && text.length()<=max && text.indexOf(0)<0;
    }

    private static void require(boolean valid,String message) {
        if(!valid) throw new BusinessException(400,message);
    }
}
