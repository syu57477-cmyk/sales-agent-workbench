[CmdletBinding()]
param(
    [ValidateRange(1024, 65535)]
    [int]$Port = 8088
)

$ErrorActionPreference = 'Stop'
$base = "http://127.0.0.1:$Port"

function Request($path, $method = 'GET', $body = $null) {
    $options = @{ Uri = "$base$path"; Method = $method; TimeoutSec = 15 }
    if ($null -ne $body) {
        $options.ContentType = 'application/json; charset=utf-8'
        $options.Body = ConvertTo-Json $body -Compress
    }
    Invoke-RestMethod @options
}

function Assert-Result($condition, $label) {
    if (!$condition) { throw "FAIL $label" }
    Write-Host "PASS $label"
}

$mode = Request '/api/demo-mode'
Assert-Result ($mode.demo -and $mode.ragEnabled -and !$mode.modelEnabled) 'isolated demo mode'
$health = Request '/api/health'
Assert-Result ($health.status -eq 'ok') 'health'
$homeResponse = Invoke-WebRequest "$base/" -TimeoutSec 15
Assert-Result ($homeResponse.StatusCode -eq 200 -and $homeResponse.Content.Contains('/app.js')) 'browser entry point'

$suffix = [Guid]::NewGuid().ToString('N').Substring(0, 6)
$name = "青禾验收-$suffix"
$customer = Request '/api/customers' 'POST' @{
    name = $name; email = "qinghe-$suffix@example.invalid"; intentionLevel = 'HIGH'
}
$id = $customer.id
Assert-Result ($id -and $customer.name -eq $name) 'customer create'
$encodedName = [uri]::EscapeDataString($name)
$found = Request "/api/customers?name=$encodedName"
Assert-Result ($found.id -contains $id) 'customer lookup'
$follow = Request "/api/customers/$id/follow-ups" 'POST' @{
    channel = 'MEETING'; content = '确认试用范围与验收指标。';
    result = '已确认两家门店参加试用。'; nextFollowUpAt = '2027-01-05T14:30'
}
$timeline = Request "/api/customers/$id/follow-ups"
Assert-Result ($follow.customerId -eq $id -and $timeline.items[0].id -eq $follow.id) 'follow-up persistence'
$analysis = Request "/api/customers/$id/ai-analysis" 'POST'
Assert-Result ($analysis.customerSummary.Contains($follow.result) -and $analysis.recommendedAction.Contains('2027-01-05 14:30') -and $analysis.suggestedMessage) 'rule-based analysis'
$agent = Request '/api/agent/chat' 'POST' @{ message = "查客户 $name" }
Assert-Result ($agent.toolUsed -and $agent.toolName -eq 'get_customer_by_name' -and $agent.answer.Contains($follow.result)) 'customer query tool with latest follow-up'
$missing = Request '/api/agent/chat' 'POST' @{ message = '查客户 不存在的客户' }
Assert-Result ($missing.toolUsed -and $missing.answer.Contains('没有找到')) 'unknown customer'
$keyword = [uri]::EscapeDataString('报价')
$hits = Request "/api/knowledge/search?query=$keyword&limit=5"
Assert-Result ($hits.items[0].documentTitle -eq '报价审批与有效期') 'knowledge keyword search'
$answer = Request '/api/knowledge/ask' 'POST' @{ question = '试用申请的流程是什么？'; topK = 3 }
Assert-Result ($answer.answer.Contains('14 天') -and $answer.answer.Contains('[来源1]') -and $answer.sources[0].title -eq '试用申请与验收流程') 'grounded offline answer'
$documentId = $answer.sources[0].documentId
$document = Request "/api/knowledge/documents/$documentId"
Assert-Result ($document.indexStatus -eq 'READY' -and $document.content.Contains('14 天')) 'source document retrieval'
$insufficient = Request '/api/knowledge/ask' 'POST' @{ question = '海王星大气化学成分'; topK = 3 }
Assert-Result ($insufficient.sources.Count -eq 0 -and $insufficient.answer.Contains('没有足够信息')) 'out-of-scope question'


$agentCustomer = $agent.customers[0]
Assert-Result ($agentCustomer.id -eq $id -and $agentCustomer.name -eq $name) 'agent customer reference'
$draft = Request "/api/customers/$id/tasks/draft"
Assert-Result ($draft.sourceFollowUpId -eq $follow.id -and $draft.sourceSummary -eq $follow.result) 'task draft uses latest follow-up'
$emptyTasks = Request "/api/customers/$id/tasks"
Assert-Result ($emptyTasks.items.Count -eq 0) 'draft does not create task'
$taskData = @{
    title = '确认验收指标'; assignee = '演示销售'; dueAt = '2031-01-05T14:30';
    sourceFollowUpId = $draft.sourceFollowUpId; requestId = [Guid]::NewGuid().ToString()
}
$task = Request "/api/customers/$id/tasks" 'POST' $taskData
$duplicate = Request "/api/customers/$id/tasks" 'POST' $taskData
$listed = Request "/api/customers/$id/tasks"
Assert-Result ($task.id -eq $duplicate.id -and $listed.items.Count -eq 1) 'task create and idempotent retry'
$completeData = @{channel = 'MEETING'; result = '已确认库存同步延迟与异常率两项指标。'}
$completed = Request "/api/customers/$id/tasks/$($task.id)/complete" 'POST' $completeData
$retried = Request "/api/customers/$id/tasks/$($task.id)/complete" 'POST' $completeData
$updated = Request "/api/customers/$id/follow-ups"
Assert-Result ($completed.completedAt -and $retried.completionFollowUpId -eq $completed.completionFollowUpId -and $updated.totalElements -eq 2 -and $updated.items[0].id -eq $completed.completionFollowUpId) 'completion and single follow-up'
$refreshed = Request '/api/agent/chat' 'POST' @{message = "查客户 $name"}
Assert-Result ($refreshed.answer.Contains($completeData.result)) 'Agent sees latest completion result'
$namesake = Request '/api/customers' 'POST' @{name = $name; intentionLevel = 'LOW'}
$ambiguous = Request '/api/agent/chat' 'POST' @{message = "查客户 $name"}
Assert-Result ($ambiguous.customers.Count -eq 2 -and $ambiguous.customers.id -contains $id -and $ambiguous.customers.id -contains $namesake.id) 'same-name customer references'
