package com.agent.training.common.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 分页插件（公共配置，各 service 模块引入 common 后即可生效）。
 * <p>
 * 作用：在调用 {@code page(Page, queryWrapper)} 时，自动执行 COUNT 查询并给 SELECT 加上 LIMIT/OFFSET，
 * 这样 {@code IPage.getTotal()} 才有值。不注册本插件时，分页只会查当前页数据，total 始终为 0。
 * <p>
 * 与「自己的分页组件」无关：业务层可以继续用你自己的分页结构（例如 {@link com.agent.training.common.model.PageResult}、
 * 或各模块自己的 list+total DTO）。本配置只保证 MyBatis-Plus 的 page() 底层能正确拿到 total 和分页数据。
 */
@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.POSTGRE_SQL));
        return interceptor;
    }
}
