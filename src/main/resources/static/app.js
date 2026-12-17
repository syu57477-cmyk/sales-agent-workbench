"use strict";

const $ = (id) => document.getElementById(id);
const accents = ["mint", "ochre", "iris", "sky"];
const levels = { HIGH: "高意向", MEDIUM: "中意向", LOW: "低意向" };
const channels = { PHONE: "电话", WECHAT: "微信", EMAIL: "邮件", MEETING: "会议" };
const indexLabels = { READY: "可检索", PENDING: "待索引", FAILED: "索引失败" };
const pageSize = 12;
let customers = [];
let selected = null;
let customerPage = 0;
let followPage = 0;
let taskPage = 0;
let taskVersion = 0;
let taskFormContext = null;
let completingTask = null;
let documentPage = 0;
let customerTotal = 0;
let customerQuery = "";
let listVersion = 0;
let followVersion = 0;
let analysisVersion = 0;
let dialogCustomerId = null;
let toastTimer;

function node(tag, text, className) {
  const element = document.createElement(tag);
  if (text != null) element.textContent = text;
  if (className) element.className = className;
  return element;
}

function levelTag(level) {
  const badge = node("span", levels[level] || "未标注", "tag");
  badge.dataset.level = level;
  return badge;
}

function setMessage(container, message, className = "muted") {
  container.replaceChildren(node("p", message, className));
}

function showToast(message) {
  window.clearTimeout(toastTimer);
  $("toast").textContent = message;
  $("toast").hidden = false;
  toastTimer = window.setTimeout(() => { $("toast").hidden = true; }, 3000);
}

async function api(path, method = "GET", body) {
  let response;
  try {
    response = await fetch(path, {
      method,
      headers: body === undefined ? {} : { "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body)
    });
  } catch {
    throw new Error("无法连接应用服务，请确认服务已启动。");
  }
  if (response.ok) return response.status === 204 ? null : response.json();
  const data = await response.json().catch(() => ({}));
  const stage = {
    EMBEDDING: "嵌入服务不可用，请检查 SiliconFlow 配置和连接。",
    VECTOR_INDEX: "向量索引不可用，请检查 Qdrant 配置和连接。",
    ANSWER_MODEL: "答复模型不可用，请检查 DeepSeek 配置和连接。",
    DISABLED: "知识问答当前未启用，可使用关键词搜索。"
  };
  const messages = {
    400: "输入不符合要求，请检查必填字段和长度。",
    404: "记录不存在或已被移除。",
    409: "这项任务已提交或已完成，请刷新后核对当前记录。",
    502: "上游返回无效结果，请查看服务日志。",
    503: "此功能暂时不可用，请检查相应服务配置。"
  };
  throw new Error(stage[data.stage] || messages[response.status] || "请求失败，请稍后重试。");
}

async function withButton(button, label, action) {
  const original = Array.from(button.childNodes);
  button.disabled = true;
  button.textContent = label;
  try {
    await action();
  } finally {
    button.replaceChildren(...original);
    button.disabled = false;
  }
}

function pagination(prefix, previous, next, label, page, total) {
  $(prefix).hidden = total <= 1;
  $(previous).disabled = page <= 0;
  $(next).disabled = page + 1 >= total;
  $(label).textContent = "第 " + (page + 1) + " / " + total + " 页";
}

function renderCustomerRows() {
  const rows = $("customer-rows");
  const fragment = document.createDocumentFragment();
  for (const customer of customers) {
    const row = node("tr");
    row.classList.toggle("selected", customer.id === selected?.id);
    const nameCell = node("td");
    const select = node("button", customer.name, "customer-link");
    select.type = "button";
    select.setAttribute("aria-pressed", String(customer.id === selected?.id));
    select.textContent = "";
    const mark = node("span", Array.from(customer.name)[0], "record-mark");
    mark.dataset.accent = accents[(customer.id - 1) % accents.length];
    mark.setAttribute("aria-hidden", "true");
    const identity = node("span", null, "record-identity");
    identity.append(node("strong", customer.name));
    if (customer.email || customer.phone) {
      const contact = node("small", customer.email || customer.phone);
      contact.setAttribute("aria-hidden", "true");
      identity.append(contact);
    }
    select.append(mark, identity);
    select.addEventListener("click", () => selectCustomer(customer));
    nameCell.append(select);
    const statusCell = node("td");
    statusCell.append(levelTag(customer.intentionLevel));
    row.append(nameCell, statusCell);
    fragment.append(row);
  }
  if (!customers.length) {
    const row = node("tr");
    const cell = node("td", "没有符合条件的客户。", "muted");
    cell.colSpan = 2;
    row.append(cell);
    fragment.append(row);
  }
  rows.replaceChildren(fragment);
  const count = customerQuery ? customers.length : customerTotal;
  $("customer-count").textContent = customerQuery ? "命中 " + count + " 位" : count + " 位";
}

async function loadCustomers(preferred) {
  const request = ++listVersion;
  const query = customerQuery;
  const page = customerPage;
  $("customer-feedback").textContent = "";
  try {
    const result = await api(query
      ? "/api/customers?name=" + encodeURIComponent(query)
      : "/api/customers?page=" + page + "&size=" + pageSize);
    if (request !== listVersion) return;
    customers = query ? result : result.items;
    if (!query) customerTotal = result.totalElements;
    pagination("pagination", "previous", "next", "page-label", page, query ? 0 : result.totalPages);
    const next = preferred || customers.find(({ id }) => id === selected?.id) || customers[0] || null;
    if (next?.id !== selected?.id || preferred) {
      await selectCustomer(next);
    } else {
      renderCustomerRows();
    }
  } catch (error) {
    if (request === listVersion) $("customer-feedback").textContent = error.message;
  }
}

async function selectCustomer(customer) {
  selected = customer;
  ++analysisVersion;
  $("analyze").disabled = false;
  $("analyze").textContent = "生成分析";
  $("analysis-result").replaceChildren();
  renderCustomerRows();
  $("no-customer").hidden = Boolean(customer);
  $("selected-customer").hidden = !customer;
  if (!customer) return;
  $("avatar").textContent = Array.from(customer.name)[0];
  $("avatar").dataset.accent = accents[(customer.id - 1) % accents.length];
  $("detail-name").textContent = customer.name;
  $("detail-contact").textContent = [customer.email, customer.phone].filter(Boolean).join(" · ") || "未填写联系方式";
  $("detail-id").textContent = "客户编号 " + customer.id;
  $("detail-level").textContent = levels[customer.intentionLevel] || "未标注";
  $("detail-level").dataset.level = customer.intentionLevel;
  followPage = 0;
  taskPage = 0;
  await Promise.all([loadFollowUps(customer.id), loadTasks(customer.id)]);
}

function formatTime(value) {
  return value?.replace("T", " ").slice(0, 16) || "";
}

async function loadFollowUps(customerId) {
  const request = ++followVersion;
  const page = followPage;
  const list = $("follow-list");
  setMessage(list, "正在读取跟进记录…");
  $("follow-pagination").hidden = true;
  try {
    const data = await api("/api/customers/" + customerId + "/follow-ups?page=" + page + "&size=8");
    if (request !== followVersion || customerId !== selected?.id) return;
    if (!data.items.length) {
      setMessage(list, "暂无跟进记录。");
      return;
    }
    list.replaceChildren(...data.items.map((item) => {
      const entry = node("div", null, "timeline-item");
      const meta = node("div", null, "timeline-meta");
      meta.append(node("strong", channels[item.channel] || item.channel), formatTime(item.createdAt));
      entry.append(meta, node("p", item.content));
      if (item.result) entry.append(node("p", "结果：" + item.result, "muted"));
      if (item.nextFollowUpAt) entry.append(node("p", "下次跟进：" + formatTime(item.nextFollowUpAt), "muted"));
      return entry;
    }));
    pagination("follow-pagination", "follow-previous", "follow-next", "follow-page-label", page, data.totalPages);
  } catch (error) {
    if (request === followVersion && customerId === selected?.id) setMessage(list, error.message, "feedback");
  }
}

function openCustomerForm(customer) {
  const form = $("customer-form");
  form.reset();
  form.querySelector(".feedback").textContent = "";
  dialogCustomerId = customer?.id ?? null;
  $("customer-form-title").textContent = customer ? "编辑客户" : "新增客户";
  if (customer) {
    for (const field of ["name", "email", "phone", "intentionLevel"]) {
      form.elements.namedItem(field).value = customer[field] || "";
    }
  }
  $("customer-dialog").showModal();
}

async function saveCustomer(event) {
  event.preventDefault();
  const form = event.currentTarget;
  const data = Object.fromEntries(new FormData(form));
  const id = dialogCustomerId;
  const feedback = form.querySelector(".feedback");
  feedback.textContent = "";
  await withButton(event.submitter, "正在保存…", async () => {
    let customer;
    try {
      customer = await api(id ? "/api/customers/" + id : "/api/customers", id ? "PUT" : "POST", data);
    } catch (error) {
      feedback.textContent = error.message;
      return;
    }
    $("customer-dialog").close();
    showToast(id ? "已更新客户资料" : "已新增客户");
    customerQuery = id ? "" : customer.name;
    $("customer-name").value = customerQuery;
    $("clear-search").hidden = !customerQuery;
    customerPage = 0;
    if (!id) customerTotal += 1;
    await loadCustomers(customer);
  });
}

async function saveFollowUp(event) {
  event.preventDefault();
  if (!selected) return;
  const form = event.currentTarget;
  const customerId = selected.id;
  const data = Object.fromEntries(new FormData(form));
  data.nextFollowUpAt ||= null;
  const feedback = form.querySelector(".feedback");
  feedback.textContent = "";
  await withButton(event.submitter, "正在保存…", async () => {
    try {
      await api("/api/customers/" + customerId + "/follow-ups", "POST", data);
    } catch (error) {
      feedback.textContent = error.message;
      return;
    }
    $("follow-dialog").close();
    showToast("已保存跟进记录");
    if (selected?.id === customerId) {
      ++analysisVersion;
      $("analysis-result").replaceChildren();
      $("analyze").disabled = false;
      $("analyze").textContent = "生成分析";
      followPage = 0;
      await loadFollowUps(customerId);
    }
  });
}

async function analyze() {
  const customerId = selected.id;
  const version = ++analysisVersion;
  const button = $("analyze");
  const result = $("analysis-result");
  button.disabled = true;
  button.textContent = "正在分析…";
  setMessage(result, "正在根据客户资料和跟进记录生成分析…", "muted subtle");
  try {
    const data = await api("/api/customers/" + customerId + "/ai-analysis", "POST");
    if (version !== analysisVersion) return;
    const fields = [
      ["客户概况", data.customerSummary], ["意向判断", data.intentionAssessment],
      ["下一步行动", data.recommendedAction], ["沟通话术", data.suggestedMessage],
      ["待确认事项", data.riskFlags?.join("；")]
    ];
    const grid = node("div", null, "analysis-grid");
    for (const [label, value] of fields) {
      if (!value) continue;
      const item = node("div");
      item.append(node("strong", label), node("p", value));
      grid.append(item);
    }
    result.replaceChildren(grid);
  } catch (error) {
    if (version === analysisVersion) setMessage(result, error.message, "feedback");
  } finally {
    if (version === analysisVersion) {
      button.disabled = false;
      button.textContent = "生成分析";
    }
  }
}

async function loadTasks(customerId) {
  const version = ++taskVersion;
  const page = taskPage;
  const list = $("task-list");
  setMessage(list, "正在读取待办…");
  $("task-pagination").hidden = true;
  try {
    const data = await api("/api/customers/" + customerId + "/tasks?page=" + page + "&size=5");
    if (version !== taskVersion || customerId !== selected?.id) return;
    if (!data.items.length) {
      setMessage(list, "暂无任务。");
      return;
    }
    list.replaceChildren(...data.items.map((task) => {
      const row = node("div", null, "task-row");
      const info = node("div", null, "task-info");
      const title = node("strong", task.title, "body-text");
      const date = task.completedAt || task.dueAt;
      const deadline = task.completedAt ? "完成 " : "截止 ";
      const overdue = !task.completedAt && new Date(task.dueAt).getTime() < Date.now();
      const status = node("span", task.completedAt ? "已完成" : overdue ? "已逾期" : "待完成", "tag");
      if (overdue) status.classList.add("task-overdue");
      if (task.completedAt) status.classList.add("task-complete");
      const references = [];
      if (task.sourceFollowUpId) references.push("来源跟进 #" + task.sourceFollowUpId);
      if (task.completionFollowUpId) references.push("结果跟进 #" + task.completionFollowUpId);
      info.append(title, status, node("p", task.assignee + " · " + deadline + formatTime(date), "muted"));
      if (references.length) info.append(node("p", references.join(" · "), "muted"));
      row.append(info);
      if (!task.completedAt) {
        const complete = node("button", "标记完成");
        complete.type = "button";
        complete.setAttribute("aria-label", "标记完成：" + task.title);
        complete.addEventListener("click", () => openCompletionForm(task));
        row.append(complete);
      }
      return row;
    }));
    pagination("task-pagination", "task-previous", "task-next", "task-page-label", page, data.totalPages);
  } catch (error) {
    if (version === taskVersion && customerId === selected?.id) setMessage(list, error.message, "feedback");
  }
}

function openTaskForm(customer, draft = null) {
  const form = $("task-form");
  form.reset();
  form.querySelector(".feedback").textContent = "";
  taskFormContext = {
    customerId: customer.id,
    sourceFollowUpId: draft?.sourceFollowUpId ?? null,
    requestId: crypto.randomUUID(),
    fromAgent: Boolean(draft)
  };
  $("task-form-title").textContent = draft ? "确认跟进任务草稿" : "新增跟进任务";
  $("task-form-customer").textContent = customer.name + " · 客户编号 " + customer.id;
  const source = $("task-draft-source");
  source.hidden = !draft;
  source.textContent = draft?.sourceFollowUpId
    ? "规则草稿 · 来源跟进 #" + draft.sourceFollowUpId + "：" + draft.sourceSummary
    : "规则草稿 · 当前客户暂无跟进记录。";
  if (draft) {
    form.elements.namedItem("title").value = draft.title;
    if (draft.suggestedDueAt) form.elements.namedItem("dueAt").value = draft.suggestedDueAt.slice(0, 16);
  }
  $("task-dialog").showModal();
}

async function openTaskDraft(customer, button, container) {
  container.querySelector(".task-error")?.remove();
  await withButton(button, "正在起草…", async () => {
    try {
      const draft = await api("/api/customers/" + customer.id + "/tasks/draft");
      if (!$("task-dialog").open) openTaskForm(customer, draft);
    } catch (error) {
      container.append(node("p", error.message, "feedback task-error"));
    }
  });
}

async function saveTask(event) {
  event.preventDefault();
  const form = event.currentTarget;
  const context = taskFormContext;
  const data = Object.fromEntries(new FormData(form));
  data.requestId = context.requestId;
  data.sourceFollowUpId = context.sourceFollowUpId;
  const feedback = form.querySelector(".feedback");
  feedback.textContent = "";

  await withButton(event.submitter, "正在创建…", async () => {
    try {
      await api("/api/customers/" + context.customerId + "/tasks", "POST", data);
    } catch (error) {
      feedback.textContent = error.message;
      return;
    }
    $("task-dialog").close();
    showToast("已创建跟进任务");
    if (context.fromAgent) {
      try {
        const customer = await api("/api/customers/" + context.customerId);
        document.querySelector('[data-view="customers"]').click();
        await selectCustomer(customer);
        $("task-section").scrollIntoView({ block: "nearest" });
      } catch (error) {
        showToast("任务已保存。读取客户详情失败：" + error.message);
      }
    } else if (selected?.id === context.customerId) {
      taskPage = 0;
      await loadTasks(context.customerId);
    }
  });
}

function openCompletionForm(task) {
  const form = $("complete-task-form");
  form.reset();
  form.querySelector(".feedback").textContent = "";
  $("complete-task-name").textContent = task.title;
  completingTask = task;
  $("complete-task-dialog").showModal();
}

async function completeTask(event) {
  event.preventDefault();
  const form = event.currentTarget;
  const task = completingTask;
  const data = Object.fromEntries(new FormData(form));
  const feedback = form.querySelector(".feedback");
  feedback.textContent = "";
  await withButton(event.submitter, "正在保存…", async () => {
    try {
      await api("/api/customers/" + task.customerId + "/tasks/" + task.id + "/complete", "POST", data);
    } catch (error) {
      feedback.textContent = error.message;
      return;
    }
    $("complete-task-dialog").close();
    showToast("任务已完成，结果已写入跟进记录");
    if (selected?.id === task.customerId) {
      followPage = 0;
      taskPage = 0;
      ++analysisVersion;
      $("analysis-result").replaceChildren();
      $("analyze").disabled = false;
      $("analyze").textContent = "生成分析";
      await Promise.all([loadTasks(task.customerId), loadFollowUps(task.customerId)]);
    }
  });
}

function renderAgentTaskActions(container, customers) {
  if (!customers?.length) return;
  const actions = node("div", null, "agent-task-actions");
  if (customers.length > 1) actions.append(node("p", "选择要起草任务的客户。", "muted"));
  for (const customer of customers) {
    const label = customers.length === 1 ? "起草跟进任务" : customer.name + "（编号 " + customer.id + "）";
    const button = node("button", label);
    button.type = "button";
    button.addEventListener("click", () => openTaskDraft(customer, button, actions));
    actions.append(button);
  }
  container.append(actions);
}

async function submitAgent(event) {
  event.preventDefault();
  const message = $("agent-message").value.trim();
  if (!message) return;
  const log = $("agent-log");
  $("agent-placeholder")?.remove();
  const pending = node("div", "正在查询…", "message");
  log.append(node("div", message, "message user body-text"), pending);
  $("agent-message").value = "";
  log.scrollTop = log.scrollHeight;
  await withButton(event.submitter, "查询中…", async () => {
    try {
      const result = await api("/api/agent/chat", "POST", { message });
      pending.replaceChildren(node("p", result.answer, "body-text"));
      if (result.toolUsed) pending.append(node("span", "已调用 " + result.toolName, "tag"));
      renderAgentTaskActions(pending, result.customers);
    } catch (error) {
      setMessage(pending, error.message, "feedback");
    }
    log.scrollTop = log.scrollHeight;
  });
}

async function openDocument(id) {
  $("source-title").textContent = "读取文档…";
  $("source-meta").textContent = "";
  $("source-body").textContent = "";
  $("source-dialog").showModal();
  try {
    const doc = await api("/api/knowledge/documents/" + id);
    $("source-title").textContent = doc.title;
    $("source-meta").textContent = (indexLabels[doc.indexStatus] || doc.indexStatus) + " · " + doc.chunkCount + " 个片段";
    $("source-body").textContent = doc.content;
  } catch (error) {
    $("source-title").textContent = "文档读取失败";
    $("source-body").textContent = error.message;
  }
}

function sourceButton(label, id, className) {
  const button = node("button", label, className);
  button.type = "button";
  button.addEventListener("click", () => openDocument(id));
  return button;
}

async function loadDocuments() {
  const page = documentPage;
  const list = $("document-list");
  list.replaceChildren(node("li", "正在读取文档…", "muted"));
  try {
    const result = await api("/api/knowledge/documents?page=" + page + "&size=" + pageSize);
    if (page !== documentPage) return;
    list.replaceChildren(...result.items.map((doc) => {
      const row = node("li");
      row.append(sourceButton(doc.title, doc.id, "document-link"),
        node("p", (indexLabels[doc.indexStatus] || doc.indexStatus) + " · " + doc.chunkCount + " 个片段", "muted"));
      return row;
    }));
    if (!result.items.length) list.append(node("li", "暂未录入知识文档。", "muted"));
    pagination("document-pagination", "doc-previous", "doc-next", "doc-page-label", page, result.totalPages);
  } catch (error) {
    if (page === documentPage) list.replaceChildren(node("li", error.message, "feedback"));
  }
}

async function queryKnowledge(event) {
  event.preventDefault();
  const input = $("knowledge-question").value.trim();
  if (!input) return;
  const isAsk = event.submitter.value === "ask";
  const result = $("knowledge-result");
  const buttons = event.currentTarget.querySelectorAll("button[type=submit]");
  buttons.forEach((button) => { button.disabled = true; });
  setMessage(result, "正在检索资料…", "muted subtle");
  try {
    const response = isAsk
      ? await api("/api/knowledge/ask", "POST", { question: input, topK: 3 })
      : await api("/api/knowledge/search?query=" + encodeURIComponent(input) + "&limit=5");
    const sources = isAsk ? response.sources : response.items;
    result.replaceChildren();
    if (isAsk) result.append(node("h3", "答复"), node("p", response.answer, "body-text subtle"));
    if (!sources.length) {
      if (!isAsk) result.append(node("p", "没有匹配文档，可以缩短关键词再试。", "muted subtle"));
      return;
    }
    result.append(node("h3", isAsk ? "引用来源" : "关键词命中"));
    for (const item of sources) {
      const card = node("div", null, "source-item");
      const title = isAsk ? "[" + item.sourceNumber + "] " + item.title : item.documentTitle;
      card.append(sourceButton(title, item.documentId, "source-link"),
        node("p", item.excerpt || item.content, "body-text muted"));
      result.append(card);
    }
  } catch (error) {
    setMessage(result, error.message, "feedback");
  } finally {
    buttons.forEach((button) => { button.disabled = false; });
  }
}

document.querySelectorAll("[data-view]").forEach((button) => {
  button.addEventListener("click", () => {
    for (const tab of document.querySelectorAll("[data-view]")) {
      const active = tab === button;
      $(tab.dataset.view).hidden = !active;
      if (active) tab.setAttribute("aria-current", "page");
      else tab.removeAttribute("aria-current");
    }
    $("breadcrumb").textContent = button.textContent.trim().replace(/^✧\s*/, "");
    if (button.dataset.view === "knowledge") loadDocuments();
  });
});

document.querySelectorAll("[data-close]").forEach((button) => {
  button.addEventListener("click", () => {
    const dialog = button.closest("dialog");
    if (!dialog.querySelector("button[type=submit]:disabled")) dialog.close();
  });
});
document.querySelectorAll("dialog").forEach((dialog) => {
  dialog.addEventListener("cancel", (event) => {
    if (dialog.querySelector("button[type=submit]:disabled")) event.preventDefault();
  });
});
$("open-customer").addEventListener("click", () => openCustomerForm(null));
$("edit-customer").addEventListener("click", () => openCustomerForm(selected));
$("open-follow").addEventListener("click", () => {
  $("follow-form").reset();
  $("follow-form").querySelector(".feedback").textContent = "";
  $("follow-dialog").showModal();
});
$("open-task").addEventListener("click", () => openTaskForm(selected));
$("task-form").addEventListener("submit", saveTask);
$("complete-task-form").addEventListener("submit", completeTask);
$("task-previous").addEventListener("click", () => { taskPage -= 1; loadTasks(selected.id); });
$("task-next").addEventListener("click", () => { taskPage += 1; loadTasks(selected.id); });
$("customer-form").addEventListener("submit", saveCustomer);
$("follow-form").addEventListener("submit", saveFollowUp);
$("analyze").addEventListener("click", analyze);
$("agent-form").addEventListener("submit", submitAgent);
$("knowledge-form").addEventListener("submit", queryKnowledge);
$("search-customers").addEventListener("submit", (event) => {
  event.preventDefault();
  customerQuery = $("customer-name").value.trim();
  $("clear-search").hidden = !customerQuery;
  customerPage = 0;
  loadCustomers();
});
$("clear-search").addEventListener("click", () => {
  $("customer-name").value = "";
  $("search-customers").requestSubmit();
});
$("previous").addEventListener("click", () => { customerPage -= 1; loadCustomers(); });
$("next").addEventListener("click", () => { customerPage += 1; loadCustomers(); });
$("follow-previous").addEventListener("click", () => { followPage -= 1; loadFollowUps(selected.id); });
$("follow-next").addEventListener("click", () => { followPage += 1; loadFollowUps(selected.id); });
$("doc-previous").addEventListener("click", () => { documentPage -= 1; loadDocuments(); });
$("doc-next").addEventListener("click", () => { documentPage += 1; loadDocuments(); });
document.querySelectorAll("[data-agent]").forEach((button) => {
  button.addEventListener("click", () => { $("agent-message").value = button.dataset.agent; $("agent-message").focus(); });
});
document.querySelectorAll("[data-question]").forEach((button) => {
  button.addEventListener("click", () => { $("knowledge-question").value = button.dataset.question; $("knowledge-question").focus(); });
});

async function initialize() {
  try {
    const mode = await api("/api/demo-mode");
    $("mode").textContent = mode.demo ? "离线模拟 · H2" : "外部配置 · MySQL";
    $("mode").dataset.state = "connected";
    $("analysis-mode").textContent = mode.demo ? "规则分析模拟" : mode.modelEnabled ? "DeepSeek 分析" : "模型未启用";
    $("agent-mode").textContent = mode.demo ? "固定指令路由 · 真实查询本地客户库" : "DeepSeek 工具调用 · 只读客户数据";
    $("knowledge-mode").textContent = mode.demo ? "本地字符向量检索 · 原文摘取模拟"
      : mode.ragEnabled && mode.modelEnabled ? "SiliconFlow · Qdrant · DeepSeek" : "可使用关键词检索 · 问答依赖未启用";
  } catch {
    $("mode").textContent = "服务连接失败";
    $("mode").dataset.state = "offline";
  }
  await loadCustomers();
}

initialize();
