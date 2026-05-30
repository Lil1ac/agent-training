# views 目录边界

`views` 只放路由直接挂载的页面入口，按访问角色归类：

- `public/`：登录、SSO 回调等未登录公共页面。
- `student/`：学生学习、训练、执行记录相关页面。
- `teacher/`：教师工作台、任务、执行、统计相关页面。
- `admin/`：管理员数据、用户、审计、资源池相关页面。

可复用业务容器、画布、配置面板、抽屉、运行展示等不放在 `views`。例如工作流编辑器归入 `components/workflow/WorkflowEditor.vue`，由学生页面 `student/WorkflowWorkbench.vue` 作为路由入口加载。
