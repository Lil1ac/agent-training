-- 平台共享的教学数据源。只初始化缺失项，升级时不重写发布者维护过的值。
CREATE TABLE IF NOT EXISTS resource_practice_entry (
    tool VARCHAR(40) NOT NULL,
    subject VARCHAR(100) NOT NULL,
    aliases TEXT NOT NULL,
    content TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    revision BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    editor_id UUID,
    PRIMARY KEY(tool,subject)
);
INSERT INTO resource_practice_entry(tool,subject,aliases,content) VALUES
    ('library.stock','活着','活着','《活着》可借3本，位于二楼。'),
    ('library.stock','围城','围城','《围城》可借0本，位于三楼。'),
    ('library.stock','边城','边城','《边城》可借1本，位于一楼。'),
    ('library.policy','续借','续借','每本书可续借1次。'),
    ('library.policy','借期','借期|多久|多少天|几天','图书借期为30天。'),
    ('library.policy','上限','几本|上限','每人最多借5本书。'),
    ('campus.rules','请假','请假|审批','[D1] 请假不超过3天由辅导员审批，超过3天由学院审批。'),
    ('campus.rules','活动室','活动室|预约','[D2] 活动室需提前2天预约。'),
    ('campus.rules','学生证','学生证|补办','[D3] 补办学生证请前往学生服务中心。'),
    ('travel.weather','杭州','杭州','浙江省博物馆'),
    ('travel.weather','南京','南京','南京博物院'),
    ('travel.weather','苏州','苏州','拙政园'),
    ('travel.hours','浙江省博物馆','浙江省博物馆','09:00'),
    ('travel.hours','南京博物院','南京博物院','08:30'),
    ('travel.hours','拙政园','拙政园','07:30')
ON CONFLICT (tool,subject) DO NOTHING;
