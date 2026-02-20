package com.agent.training.user.entity;

import com.agent.training.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("users")
public class User extends BaseEntity {
    private String username;
    private String password;
    private String email;
    private String avatar;
    private String role;
    /**
     * 学生专属 Dify App ID（自由实验模式使用）。
     * 说明：一个学生全任务复用同一个 App，每次运行前由后端同步 Draft。
     */
    private String difyAppId;
}
