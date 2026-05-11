#!/usr/bin/env python3
"""生成并发测试响应时间对比图"""

import matplotlib.pyplot as plt
import matplotlib
matplotlib.use('Agg')
plt.rcParams['font.sans-serif'] = ['SimHei', 'DejaVu Sans', 'Arial Unicode MS']
plt.rcParams['axes.unicode_minus'] = False

# ============== 图6-5: 关键接口并发测试响应时间 ==============
fig, axes = plt.subplots(1, 2, figsize=(14, 6))

# 数据
interfaces = ['任务列表', '工作流视图', '步骤校验', '运行前预检', '执行轨迹列表']
concurrency = [10, 20, 50]

# 平均响应时间 (ms)
avg_response = {
    '任务列表': [3040, 6299, 16572],
    '工作流视图': [752, 1520, 4026],
    '步骤校验': [227, 430, 664],
    '运行前预检': [194, 388, 853],
    '执行轨迹列表': [544, 1096, 2917],
}

# 95%响应时间 (ms)
p95_response = {
    '任务列表': [7710, 15825, 60375],
    '工作流视图': [1789, 3652, 13537],
    '步骤校验': [707, 1469, 1836],
    '运行前预检': [694, 1238, 2632],
    '执行轨迹列表': [1636, 3311, 7033],
}

# 吞吐量 (req/s)
throughput = {
    '任务列表': [2.98, 2.06, 1.50],
    '工作流视图': [12.61, 11.16, 9.30],
    '步骤校验': [40.27, 39.78, 29.22],
    '运行前预检': [41.93, 39.92, 34.09],
    '执行轨迹列表': [17.13, 14.52, 12.73],
}

colors = ['#e74c3c', '#3498db', '#2ecc71', '#f39c12', '#9b59b6']
markers = ['o', 's', '^', 'D', 'v']

# 左图: 平均响应时间
ax1 = axes[0]
for i, iface in enumerate(interfaces):
    ax1.plot(concurrency, avg_response[iface], marker=markers[i], color=colors[i],
             linewidth=2, markersize=8, label=iface)
ax1.set_xlabel('并发用户数', fontsize=12)
ax1.set_ylabel('平均响应时间/ms', fontsize=12)
ax1.set_title('(a) 平均响应时间对比', fontsize=14)
ax1.set_xticks(concurrency)
ax1.legend(loc='upper left', fontsize=9)
ax1.grid(True, alpha=0.3)
ax1.set_xlim(5, 55)

# 右图: 吞吐量
ax2 = axes[1]
for i, iface in enumerate(interfaces):
    ax2.plot(concurrency, throughput[iface], marker=markers[i], color=colors[i],
             linewidth=2, markersize=8, label=iface)
ax2.set_xlabel('并发用户数', fontsize=12)
ax2.set_ylabel('吞吐量/(req/s)', fontsize=12)
ax2.set_title('(b) 吞吐量对比', fontsize=14)
ax2.set_xticks(concurrency)
ax2.legend(loc='upper right', fontsize=9)
ax2.grid(True, alpha=0.3)
ax2.set_xlim(5, 55)

plt.tight_layout()
plt.savefig('d:/prog/agent-training/docs/thesis/论文素材/图/图6-5_关键接口并发测试.png', dpi=150, bbox_inches='tight')
plt.close()
print("图6-5 已生成")

# ============== 图6-6: 课堂并发场景工作流运行链路测试 ==============
fig, axes = plt.subplots(1, 2, figsize=(14, 6))

# 数据
students = [10, 20, 30, 40, 50, 60, 70, 80, 90, 100]
success = [10, 20, 30, 40, 50, 60, 68, 79, 83, 82]
fail = [0, 0, 0, 0, 0, 0, 2, 1, 7, 18]
first_packet = [0.320, 1.995, 4.280, 6.337, 7.067, 8.749, 10.007, 11.310, 11.372, 10.373]
complete_time = [2.952, 6.924, 10.377, 12.735, 16.542, 17.812, 19.753, 20.723, 22.773, 24.316]

# 左图: 成功率
ax1 = axes[0]
ax1.plot(students, success, 'g-o', linewidth=2, markersize=8, label='成功数')
ax1.plot(students, fail, 'r-s', linewidth=2, markersize=8, label='失败数')
ax1.set_xlabel('并发学生数', fontsize=12)
ax1.set_ylabel('数量', fontsize=12)
ax1.set_title('(a) 课堂并发运行结果', fontsize=14)
ax1.legend(loc='center right', fontsize=10)
ax1.grid(True, alpha=0.3)
ax1.set_xticks(students)
ax1.set_ylim(0, 110)

# 右图: 响应时间
ax2 = axes[1]
ax2.plot(students, first_packet, 'b-^', linewidth=2, markersize=8, label='首包返回时间')
ax2.plot(students, complete_time, 'm-D', linewidth=2, markersize=8, label='完成时间')
ax2.set_xlabel('并发学生数', fontsize=12)
ax2.set_ylabel('时间/s', fontsize=12)
ax2.set_title('(b) 平均响应时间', fontsize=14)
ax2.legend(loc='upper left', fontsize=10)
ax2.grid(True, alpha=0.3)
ax2.set_xticks(students)

plt.tight_layout()
plt.savefig('d:/prog/agent-training/docs/thesis/论文素材/图/图6-6_课堂并发场景工作流运行测试.png', dpi=150, bbox_inches='tight')
plt.close()
print("图6-6 已生成")
print("完成！")