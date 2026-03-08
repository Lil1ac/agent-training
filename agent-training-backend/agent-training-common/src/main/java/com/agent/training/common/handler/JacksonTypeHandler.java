package com.agent.training.common.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;
import org.postgresql.util.PGobject;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

/**
 * Jackson类型处理器，用于处理JSON类型转换
 */
@MappedJdbcTypes(JdbcType.OTHER)
@MappedTypes({Map.class, Map[].class, JsonNode.class})
public class JacksonTypeHandler extends BaseTypeHandler<Object> {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final Class<?> type;

    public JacksonTypeHandler(Class<?> type) {
        if (type == null) {
            this.type = Object.class;
        } else {
            this.type = type;
        }
        // System.out.println("JacksonTypeHandler initialized for type: " + this.type.getName());
    }
    
    // 添加无参构造函数，供 MyBatis 默认实例化使用
    public JacksonTypeHandler() {
        this.type = Object.class;
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType) throws SQLException {
        PGobject jsonObject = new PGobject();
        jsonObject.setType("jsonb"); // 显式告诉 PostgreSQL 驱动这是 jsonb 类型
        jsonObject.setValue(this.toJson(parameter));
        ps.setObject(i, jsonObject);
    }

    @Override
    public Object getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return this.toObject(rs.getString(columnName));
    }

    @Override
    public Object getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return this.toObject(rs.getString(columnIndex));
    }

    @Override
    public Object getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return this.toObject(cs.getString(columnIndex));
    }

    /**
     * 将对象转换为JSON字符串
     */
    private String toJson(Object object) {
        try {
            return OBJECT_MAPPER.writeValueAsString(object);
        } catch (Exception e) {
            throw new RuntimeException("Error converting object to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * 将JSON字符串转换为对象
     */
    private Object toObject(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(json, type);
        } catch (Exception e) {
            System.err.println("JacksonTypeHandler Error: Failed to parse JSON. Target Type: " + type.getName() + ", JSON content: " + json);
            e.printStackTrace();
            throw new RuntimeException("Error converting JSON to object: " + e.getMessage(), e);
        }
    }
}