// 在已打开代码图的真实工作台上执行：playwright-cli run-code <本文件内容>。
// 回归重复依赖导致的 CodeMirror 扩展身份不一致，必须经过实际生产构建页面。
async (page) => {
  const errors = [];
  const listener = message => {
    if (message.type() === 'error') errors.push(message.text());
  };
  page.on('console', listener);
  try {
    for (let i = 0; i < 2; i++) {
      await page.getByText('运行 10 秒（队列验收）', {exact: true}).first().click();
      await page.getByRole('tab', {name: '逻辑 / Prompt', exact: true}).click();
      await page.locator('.cm-editor').waitFor({state: 'visible'});
      await page.waitForTimeout(200);
      await page.getByLabel('关闭', {exact: true}).click();
    }
    if (errors.length) throw new Error(errors.join('\n'));
    return {panel_openings: 2, console_errors: errors.length};
  } finally {
    page.off('console', listener);
  }
}
