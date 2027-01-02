import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Commons as Commons
import qs.Ui

BarWidget {
  id: root
  moduleName: "lun.tipot"

  readonly property int maxText: 10000
  readonly property string stateDir: {
    var base = Quickshell.env("XDG_STATE_HOME")
    if (!base || base.length === 0) base = Quickshell.env("HOME") + "/.local/state"
    return base + "/tipot"
  }
  readonly property string runtimeDir: {
    var base = Quickshell.env("XDG_RUNTIME_DIR")
    if (!base || base.length === 0) return stateDir
    return base + "/tipot"
  }
  readonly property string statusPath: stateDir + "/sync-status.json"
  readonly property string socketPath: runtimeDir + "/tipot.sock"

  property var statusData: null
  property var categories: []
  property var groups: []
  property var looseGroups: []
  property var items: []
  property bool categoriesLoaded: false
  property bool groupsLoaded: false
  property bool itemsLoaded: false
  property bool selectionReady: false
  property bool hour24: true
  property string selectedCategoryId: ""
  property string selectedGroupId: ""
  property bool opened: false
  property bool centered: false
  property bool popoutSwitchClosing: false
  property bool newIsTask: false
  property string editingId: ""
  property string undoId: ""
  property string commandError: ""
  property bool reachable: true
  property int tick: 0

  signal noteAdded()

  readonly property bool loaded: root.categoriesLoaded && root.groupsLoaded
  readonly property bool signedIn: root.statusData !== null && root.statusData.signedIn

  readonly property string statusKey: {
    var s = root.statusData
    if (!s || !s.appRunning) return "notRunning"
    if (!root.reachable) return "notRunning"
    if (root.tick >= 0 && Math.abs(Date.now() - s.updatedAt) > 5000) return "notRunning"
    if (!s.configured) return "notConfigured"
    if (!s.signedIn) return "signedOut"
    if (s.error.length > 0) return "error"
    if (s.offline) return "offline"
    if (s.running) return "syncing"
    if (s.pendingChanges > 0) return "waiting"
    return "synced"
  }

  readonly property string glyph: {
    switch (root.statusKey) {
      case "synced": return "\u{F0160}"
      case "syncing": return "\u{F063F}"
      case "waiting": return "\u{F0167}"
      case "error": return "\u{F09E0}"
      case "offline": return "\u{F05AA}"
      case "notRunning": return "\u{F048D}"
      default: return "\u{F0163}"
    }
  }

  readonly property bool alerting: root.statusKey === "error"
  readonly property bool muted: ["notRunning", "notConfigured", "signedOut", "offline"].indexOf(root.statusKey) >= 0

  readonly property string statusDetail: {
    var s = root.statusData
    if (!s) return ""
    if (root.statusKey === "signedOut" || root.statusKey === "notConfigured") return catalog.t("status.signedOutDetail")
    if (root.statusKey === "error") return /^[A-Z].*[.!?]$/.test(s.error) ? s.error : catalog.t("error.sync_failed")
    if (s.pendingChanges > 0) return catalog.tn("status.pending", s.pendingChanges).arg(Commons.I18n.formatNumber(s.pendingChanges))
    if (s.lastSyncedAt <= 0) return catalog.t("status.neverSynced")
    return catalog.t("status.lastSynced").arg(root.locale().toString(new Date(s.lastSyncedAt), root.hour24 ? "d MMM HH:mm" : "d MMM h:mm AP"))
  }

  readonly property string noticeText: {
    if (root.commandError !== "") {
      var key = "error." + root.commandError
      var label = catalog.t(key)
      return label === key ? catalog.t("error.generic") : label
    }
    return root.undoId !== "" ? catalog.t("list.trashed") : ""
  }

  readonly property var categoryRows: {
    var rows = root.categories.map(function(category) {
      return { id: category.id, title: category.title, color: category.color, count: root.groupsFor(category.id).length }
    })
    if (root.loaded) rows.push({ id: "", title: catalog.t("column.uncategorized"), color: "", count: root.looseGroups.length })
    return rows
  }
  readonly property var categoryGroups: root.groupsFor(root.selectedCategoryId)
  readonly property string selectedCategoryTitle: {
    var found = root.categories.find(function(category) { return category.id === root.selectedCategoryId })
    return found ? found.title : (root.loaded ? catalog.t("column.uncategorized") : "")
  }
  readonly property string selectedGroupTitle: {
    var found = root.categoryGroups.find(function(group) { return group.id === root.selectedGroupId })
    if (!found) return ""
    return found.title !== "" ? found.title : catalog.t("list.untitledGroup")
  }
  readonly property var itemRows: {
    var source = root.items.slice().sort(function(a, b) { return root.itemTime(a) - root.itemTime(b) })
    var rows = []
    var lastDay = ""
    for (var i = 0; i < source.length; i++) {
      var day = new Date(root.itemTime(source[i])).toDateString()
      if (day !== lastDay) rows.push({ header: true, title: root.dayTitle(root.itemTime(source[i])) })
      lastDay = day
      rows.push({ header: false, item: source[i] })
    }
    return rows
  }

  function locale() { return Qt.locale(Commons.I18n.formatLocale) }
  function itemTime(item) { return item.at > 0 ? item.at : item.updatedAt }
  function formatTime(millis) { return root.locale().toString(new Date(millis), root.hour24 ? "HH:mm" : "h:mm AP") }
  function dayTitle(millis) {
    var day = new Date(millis)
    var today = new Date()
    var daysAgo = Math.round((new Date(today.getFullYear(), today.getMonth(), today.getDate())
      - new Date(day.getFullYear(), day.getMonth(), day.getDate())) / 86400000)
    if (daysAgo === 0) return catalog.t("date.today")
    if (daysAgo === 1) return catalog.t("date.yesterday")
    if (daysAgo >= 2 && daysAgo <= 6) return root.locale().toString(day, "dddd")
    return root.locale().toString(day, "MMMM d, yyyy")
  }

  function groupsFor(categoryId) {
    if (categoryId === "") return root.looseGroups
    return root.groups.filter(function(group) { return group.categoryId === categoryId })
  }

  function isTodayGroup(group) {
    var now = new Date()
    var title = group.title.trim().toLowerCase()
    return ["MMMM dd, dddd", "MMM dd, dddd"].some(function(format) {
      return [Qt.locale("en_US"), Qt.locale()].some(function(locale) {
        return locale.toString(now, format).toLowerCase() === title
      })
    })
  }

  function applySelection() {
    if (!root.loaded) return
    var known = root.selectedCategoryId === "" || root.categories.some(function(category) { return category.id === root.selectedCategoryId })
    if (!root.selectionReady || !known) {
      var all = root.groups.concat(root.looseGroups)
      var start = all.find(root.isTodayGroup) || all[0]
      root.selectedCategoryId = start ? start.categoryId : (root.categories.length > 0 ? root.categories[0].id : "")
      root.selectedGroupId = start ? start.id : ""
      root.selectionReady = true
    }
    var list = root.categoryGroups
    if (!list.some(function(group) { return group.id === root.selectedGroupId })) {
      var next = list.find(root.isTodayGroup) || list[0]
      root.selectedGroupId = next ? next.id : ""
    }
    root.refreshItems()
  }

  function selectCategory(id) {
    root.cancelEdit()
    root.commandError = ""
    root.selectedCategoryId = id
    root.applySelection()
  }

  function selectGroup(id) {
    root.cancelEdit()
    root.commandError = ""
    root.selectedGroupId = id
    root.refreshItems()
  }

  function stepGroup(direction) {
    var index = root.categoryGroups.findIndex(function(group) { return group.id === root.selectedGroupId })
    var next = root.categoryGroups[index + direction]
    if (index >= 0 && next) root.selectGroup(next.id)
  }

  onSelectedGroupIdChanged: {
    root.items = []
    root.itemsLoaded = false
  }

  function open() { root.show(true) }

  function show(centered) {
    if (root.opened) return
    root.centered = centered
    root.commandError = ""
    root.undoId = ""
    root.editingId = ""
    root.opened = true
    root.reload()
  }

  function close() { root.opened = false }

  function closeForPopoutSwitch() {
    root.popoutSwitchClosing = true
    root.close()
    Qt.callLater(function() { root.popoutSwitchClosing = false })
  }

  function toggle() { root.opened ? root.close() : root.show(false) }

  function reload() {
    if (root.statusKey === "notRunning") return
    core.send("categories")
    core.send("groups")
  }

  function refreshItems() {
    if (root.selectedGroupId === "") {
      root.items = []
      root.itemsLoaded = true
      return
    }
    core.send("list", { groupId: root.selectedGroupId })
  }

  function clip(value, limit) { return typeof value === "string" ? value.slice(0, limit) : "" }
  function whole(value) { return typeof value === "number" && isFinite(value) ? Math.max(0, Math.floor(value)) : 0 }
  function hex(value) { return typeof value === "string" && /^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$/.test(value) ? value : "" }
  function rows(value) {
    return Array.isArray(value) ? value.filter(function(row) {
      return row && typeof row === "object" && typeof row.id === "string" && row.id.length > 0 && row.id.length <= 64
    }) : []
  }
  function same(a, b) { return JSON.stringify(a) === JSON.stringify(b) }

  function cleanGroups(value, loose) {
    return root.rows(value).map(function(group) {
      return {
        id: group.id,
        title: root.clip(group.title, 200),
        categoryId: loose ? "" : root.clip(group.categoryId, 64),
        color: root.hex(group.color)
      }
    })
  }

  function applyStatus(raw) {
    var parsed = null
    try {
      parsed = JSON.parse(String(raw || ""))
    } catch (e) {
      parsed = null
    }
    if (!parsed || typeof parsed !== "object") {
      root.statusData = null
      return
    }
    root.statusData = {
      appRunning: parsed.appRunning === true,
      configured: parsed.configured === true,
      signedIn: parsed.signedIn === true,
      running: parsed.running === true,
      offline: parsed.offline === true,
      lastSyncedAt: root.whole(parsed.lastSyncedAt),
      pendingChanges: root.whole(parsed.pendingChanges),
      error: root.clip(parsed.error, 300),
      updatedAt: root.whole(parsed.updatedAt)
    }
    if (Math.abs(Date.now() - root.statusData.updatedAt) < 5000) root.reachable = true
  }

  function applyReply(action, request, data) {
    root.reachable = true
    if (action === "categories") {
      var categories = root.rows(data.categories).map(function(category) {
        return { id: category.id, title: root.clip(category.title, 200), color: root.hex(category.color) }
      })
      if (!root.same(categories, root.categories)) root.categories = categories
      root.hour24 = data.hour24 === true
      root.categoriesLoaded = true
    } else if (action === "groups") {
      var groups = root.cleanGroups(data.groups, false)
      var looseGroups = root.cleanGroups(data.uncategorized, true)
      if (!root.same(groups, root.groups)) root.groups = groups
      if (!root.same(looseGroups, root.looseGroups)) root.looseGroups = looseGroups
      root.groupsLoaded = true
      root.applySelection()
    } else if (action === "list") {
      if (request.groupId !== root.selectedGroupId || root.editingId !== "") return
      var items = root.rows(data.items).map(function(item) {
        return {
          id: item.id,
          text: root.clip(item.text, root.maxText),
          type: item.type === "task" || item.type === "completed_task" ? item.type : "text",
          completed: item.completed === true,
          at: root.whole(item.at),
          updatedAt: root.whole(item.updatedAt)
        }
      })
      if (!root.same(items, root.items)) root.items = items
      root.itemsLoaded = true
    } else if (action === "create_group") {
      var created = root.rows([data.group])[0]
      if (created) root.selectedGroupId = created.id
      root.reload()
    } else {
      root.commandError = ""
      if (action === "create") {
        root.noteAdded()
        if (root.selectedGroupId === "") {
          root.selectionReady = false
          root.reload()
        }
      } else if (action === "update") {
        root.editingId = ""
      } else if (action === "trash") {
        root.undoId = request.id
        undoTimer.restart()
      } else if (action === "untrash") {
        root.undoId = ""
      }
      root.refreshItems()
    }
  }

  function applyFailure(action, code) {
    if (code === "unreachable") root.reachable = false
    root.commandError = code
  }

  function addItem(value) {
    var note = String(value || "").trim()
    if (note.length === 0) return
    if (note.length > root.maxText) {
      root.commandError = "text_too_long"
      return
    }
    core.send("create", { text: note, type: root.newIsTask ? "task" : "text", groupId: root.selectedGroupId })
  }

  function createGroup() {
    root.cancelEdit()
    var today = root.categoryGroups.find(root.isTodayGroup)
    if (today) {
      root.selectGroup(today.id)
      return
    }
    core.send("create_group", { title: Qt.locale("en_US").toString(new Date(), "MMMM dd, dddd"), categoryId: root.selectedCategoryId })
  }

  function beginEdit(item) {
    root.commandError = ""
    root.editingId = item.id
  }

  function cancelEdit() { root.editingId = "" }

  function saveEdit(id, value) {
    var note = String(value || "").trim()
    if (note.length === 0) root.commandError = "empty_text"
    else if (note.length > root.maxText) root.commandError = "text_too_long"
    else core.send("update", { id: id, text: note })
  }

  function setCompleted(item, completed) { core.send("complete", { id: item.id, completed: completed }) }
  function trashItem(id) { core.send("trash", { id: id }) }
  function undoTrash() { core.send("untrash", { id: root.undoId }) }
  function copyText(value) { Quickshell.clipboardText = value }
  function syncNow() { if (root.signedIn && !syncer.busy) syncer.send("sync") }

  function openApp() {
    root.close()
    if (root.bar) root.bar.run("tipot-desktop")
  }

  onStatusKeyChanged: if (root.opened && !root.loaded) root.reload()

  implicitWidth: button.implicitWidth
  implicitHeight: button.implicitHeight

  Translations {
    id: catalog
    directory: Qt.resolvedUrl("i18n")
  }

  CoreClient {
    id: core
    path: root.socketPath
    onReplied: function(action, request, data) { root.applyReply(action, request, data) }
    onFailed: function(action, code) { root.applyFailure(action, code) }
  }

  CoreClient {
    id: syncer
    path: root.socketPath
    timeout: 35000
    onReplied: root.reload()
    onFailed: function(action, code) { root.applyFailure(action, code) }
  }

  Timer {
    interval: 2000
    running: true
    repeat: true
    onTriggered: {
      root.tick++
      if (root.opened && root.editingId === "" && !core.busy) root.reload()
    }
  }

  Timer {
    id: undoTimer
    interval: 6000
    onTriggered: root.undoId = ""
  }

  FileView {
    id: statusFile
    path: root.statusPath
    watchChanges: true
    printErrors: false
    onLoaded: root.applyStatus(text())
    onLoadFailed: root.statusData = null
    onFileChanged: reload()
  }

  WidgetButton {
    id: button
    anchors.fill: parent
    bar: root.bar
    text: root.glyph
    active: root.alerting
    dimmed: root.muted
    tooltipText: catalog.t("tooltip." + root.statusKey)
    onPressed: function(mouseButton) {
      if (mouseButton === Qt.RightButton) root.syncNow()
      else if (mouseButton === Qt.MiddleButton) root.openApp()
      else root.toggle()
    }
  }

  KeyboardPanel {
    id: panel
    anchorItem: root
    bar: root.bar
    owner: root
    open: root.opened && !root.centered
    focusTarget: panel.loadedContent ? panel.loadedContent.focusTarget : null
    contentWidth: panel.fittedContentWidth(Style.space(1000))
    contentHeight: panel.fittedContentHeight(Style.space(560))

    content: notesContent
  }

  CenterPanel {
    widget: root
    open: root.opened && root.centered
    content: notesContent
  }

  Component {
    id: notesContent

    NotesPanel {
      widget: root
      strings: catalog
    }
  }
}
