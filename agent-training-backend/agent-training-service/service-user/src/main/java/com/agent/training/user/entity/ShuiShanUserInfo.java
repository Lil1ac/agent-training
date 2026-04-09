package com.agent.training.user.entity;

import lombok.Data;

import java.util.List;

/**
 * 水杉平台用户信息
 */
@Data
public class ShuiShanUserInfo {
    private String id;
    private String username;      // 用户名
    private String realName;     // 真实姓名 (truename)
    private String phone;         // 手机号
    private String email;         // 邮箱 (mail)
    private String avatar;        // 头像 (headImgUrl)
    private String userNumber;   // 学号/工号
    private String type;         // 用户类型
    private String major;        // 专业
    private String companyId;    // 公司ID
    private List<SysRole> sysRoles;  // 水杉系统角色
}