package com.agent.training.resource.practice;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.PracticeDataClient.Query;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class PracticeCatalogPostgresTest {
    @Test
    void refusesMissingWeatherAndUnknownServers() {
        assertThat(WeatherSource.describe(0)).isEqualTo("晴");
        assertThat(WeatherSource.describe(51)).isEqualTo("毛毛雨");
        assertThatThrownBy(() -> WeatherSource.describe(-1)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new PublicPracticeQueries(new ObjectMapper(), "https://example.org/", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @EnabledIfEnvironmentVariable(named="LAB_RUN_TEST_JDBC_URL",matches=".+")
    void changesAreVisibleInTheNextLookupAndNoOtherTeacherCanOverwriteThem() throws Exception {
        var source=new PGSimpleDataSource();
        source.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        source.setUser("postgres");
        source.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        var db=new JdbcTemplate(source);
        var schema="practicedata_"+UUID.randomUUID().toString().replace("-","");
        db.execute("CREATE SCHEMA "+schema);
        try {
            source.setCurrentSchema(schema);
            String migration=new ClassPathResource("db/migration/V20261216_practice_data.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            db.execute(migration);
            var catalog=new PracticeCatalog(db,null);
            var query=new Query("library.stock","《活着》还有几本？");
            assertThat(catalog.lookup(query).text()).contains("3本");
            assertThat(catalog.lookup(new Query("library.stock","《活着的勇气》")) .text()).isEqualTo("未收录");
            assertThat(catalog.lookup(new Query("campus.rules","请假一周")) .text()).startsWith("[D1]");
            var teacher = new RequestIdentity(UUID.randomUUID(),"teacher",null);
            var edit=new PracticeCatalog.Edit("library.stock","活着","活着","《活着》可借7本，位于三楼。",true,1);
            assertThat(catalog.save(teacher,edit)).isEqualTo(2);
            db.execute(migration);
            assertThat(catalog.lookup(query).text()).contains("7本");
            assertThatThrownBy(()->catalog.save(teacher,edit)).isInstanceOf(BusinessException.class);
            var invalid=new PracticeCatalog.Edit("library.stock","活着","活着","修改",true,2);
            for(String role: new String[]{"teacher","student"}) assertThatThrownBy(()->
                    catalog.save(new RequestIdentity(UUID.randomUUID(),role,null),invalid)).isInstanceOf(BusinessException.class);
            assertThat(catalog.lookup(query).revision()).isEqualTo(2);
        } finally {
            db.execute("DROP SCHEMA "+schema+" CASCADE");
        }
    }
}
