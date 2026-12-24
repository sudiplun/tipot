import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Commons as Commons
import qs.Ui

BarWidget {
  id: root
  moduleName: "lun.tipot"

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
  property var items: []
  property string defaultGroupTitle: ""
  property bool popupOpen: false
  property bool newIsTask: false
  property string editingId: ""
  property string confirmDeleteId: ""
  property string commandError: ""
  property string editingText: ""
  property bool refreshQueued: false
  property bool reachable: true
  property int tick: 0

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
    return "synced"
  }

  readonly property string glyph: {
    switch (root.statusKey) {
      case "synced": return "\u{F0160}"
      case "syncing": return "\u{F063F}"
      case "error": return "\u{F09E0}"
      case "offline": return "\u{F05AA}"
      case "notRunning": return "\u{F048D}"
      case "notConfigured": return "\u{F0163}"
      case "signedOut": return "\u{F0163}"
      default: return "\u{F0163}"
    }
  }

  readonly property bool alerting: root.statusKey === "error"
  readonly property bool muted: root.statusKey === "notRunning" || root.statusKey === "notConfigured" || root.statusKey === "signedOut" || root.statusKey === "offline"

  function open() {
    if (!root.popupOpen) root.togglePopup()
  }

  function close() {
    root.popupOpen = false
  }

  function togglePopup() {
    root.popupOpen = !root.popupOpen
    if (root.popupOpen) {
      root.commandError = ""
      root.editingId = ""
      root.confirmDeleteId = ""
      root.editingText = ""
      statusFile.reload()
      root.refreshList()
    }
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
      lastSyncedAt: typeof parsed.lastSyncedAt === "number" && isFinite(parsed.lastSyncedAt) ? parsed.lastSyncedAt : 0,
      pendingChanges: typeof parsed.pendingChanges === "number" && isFinite(parsed.pendingChanges) ? Math.max(0, Math.floor(parsed.pendingChanges)) : 0,
      error: typeof parsed.error === "string" ? parsed.error.slice(0, 300) : "",
      updatedAt: typeof parsed.updatedAt === "number" ? parsed.updatedAt : 0
    }
    if (root.statusData.updatedAt > 0 && Math.abs(Date.now() - root.statusData.updatedAt) < 5000) root.reachable = true
  }

  function statusText() {
    return strings.t("status." + root.statusKey)
  }

  function tooltipText() {
    return strings.t("tooltip." + root.statusKey)
  }

  function lastSyncText() {
    var s = root.statusData
    if (!s || s.lastSyncedAt <= 0) return strings.t("status.neverSynced")
    var when = Qt.locale(Commons.I18n.formatLocale).toString(new Date(s.lastSyncedAt), "dd MMM HH:mm")
    return strings.t("status.lastSynced").arg(when)
  }

  function pendingText() {
    var s = root.statusData
    if (!s || s.pendingChanges <= 0) return ""
    return strings.tn("status.pending", s.pendingChanges).arg(Commons.I18n.formatNumber(s.pendingChanges))
  }

  function errorText(code) {
    var key = "error." + String(code || "")
    var label = strings.t(key)
    return label === key ? strings.t("error.generic") : label
  }

  function errorLabel() {
    if (root.commandError.length === 0) return ""
    var key = "error." + root.commandError
    var label = strings.t(key)
    return label === key ? root.commandError : label
  }

  function sendCommand(action, obj) {
    if (commandProc.running) {
      root.commandError = "busy"
      return false
    }
    var payload = obj || {}
    payload.cmd = action
    commandProc.action = action
    commandProc.payload = JSON.stringify(payload) + "\n"
    commandProc.stdinEnabled = true
    commandProc.running = true
    return true
  }

  function refreshList() {
    if (commandProc.running) {
      root.refreshQueued = true
      return
    }
    root.sendCommand("list", {})
  }

  function handleResponse(action, raw) {
    var line = String(raw || "").trim()
    if (line.length === 0) return
    var data = null
    try {
      data = JSON.parse(line)
    } catch (e) {
      data = null
    }
    if (!data || typeof data !== "object") {
      root.commandError = "generic"
      return
    }
    if (data.ok !== true) {
      root.commandError = typeof data.error === "string" ? data.error : "generic"
      return
    }
    root.commandError = ""
    root.reachable = true
    if (action === "list") {
      var list = Array.isArray(data.items) ? data.items.slice(0, 100) : []
      var clean = []
      for (var i = 0; i < list.length; i++) {
        var it = list[i]
        if (!it || typeof it !== "object") continue
        if (typeof it.id !== "string" || it.id.length === 0) continue
        if (typeof it.text !== "string") continue
        clean.push({
          id: it.id.slice(0, 64),
          text: it.text.slice(0, 10000),
          type: typeof it.type === "string" ? it.type : "text",
          completed: it.completed === true,
          groupTitle: typeof it.groupTitle === "string" ? it.groupTitle.slice(0, 200) : ""
        })
      }
      root.items = clean
      root.defaultGroupTitle = typeof data.defaultGroupTitle === "string" ? data.defaultGroupTitle.slice(0, 200) : ""
    } else if (action === "create") {
      inputField.text = ""
      root.refreshList()
    } else if (action === "update") {
      root.editingId = ""
      root.editingText = ""
      root.refreshList()
    } else if (action === "delete") {
      root.confirmDeleteId = ""
      root.refreshList()
    } else if (action === "complete") {
      root.refreshList()
    } else if (action === "sync") {
      statusFile.reload()
      root.refreshList()
    }
  }

  function addItem() {
    var value = String(inputField.text || "").trim()
    if (value.length === 0) return
    if (value.length > 10000) {
      root.commandError = "text_too_long"
      return
    }
    root.sendCommand("create", { text: value, type: root.newIsTask ? "task" : "text" })
  }

  function beginEdit(item) {
    root.editingId = item.id
    root.editingText = item.text
    root.confirmDeleteId = ""
    root.commandError = ""
  }

  function cancelEdit() {
    root.editingId = ""
    root.editingText = ""
  }

  function saveEdit(id, value) {
    var text = String(value || "").trim()
    if (text.length === 0) {
      root.commandError = "empty_text"
      return
    }
    if (text.length > 10000) {
      root.commandError = "text_too_long"
      return
    }
    root.sendCommand("update", { id: id, text: text })
  }

  function setCompleted(item, completed) {
    root.sendCommand("complete", { id: item.id, completed: completed })
  }

  function askDelete(id) {
    root.confirmDeleteId = id
    root.editingId = ""
  }

  function cancelDelete() {
    root.confirmDeleteId = ""
  }

  function deleteItem(id) {
    root.sendCommand("delete", { id: id })
  }

  function syncNow() {
    root.sendCommand("sync", {})
  }

  function openApp() {
    if (root.bar) root.bar.run("tipot-desktop")
  }

  implicitWidth: button.implicitWidth
  implicitHeight: button.implicitHeight

  Translations {
    id: strings
    directory: Qt.resolvedUrl("i18n")
  }

  Timer {
    interval: 2000
    running: true
    repeat: true
    onTriggered: root.tick++
  }

  FileView {
    id: statusFile
    path: root.statusPath
    watchChanges: true
    printErrors: false
    blockLoading: true
    onLoaded: root.applyStatus(text())
    onLoadFailed: root.statusData = null
    onFileChanged: reload()
  }

  Process {
    id: commandProc
    property string payload: ""
    property string action: ""
    command: ["socat", "-t", "10", "-", "UNIX-CONNECT:" + root.socketPath]
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: root.handleResponse(commandProc.action, text)
    }
    onStarted: {
      if (stdinEnabled) {
        write(payload)
        payload = ""
        stdinEnabled = false
      }
    }
    onExited: function(exitCode) {
      if (exitCode !== 0) {
        root.commandError = "unreachable"
        root.reachable = false
      }
      if (root.refreshQueued) {
        root.refreshQueued = false
        root.refreshList()
      }
    }
  }

  WidgetButton {
    id: button
    anchors.fill: parent
    bar: root.bar
    text: root.glyph
    active: root.alerting
    dimmed: root.muted
    tooltipText: root.tooltipText()
    onPressed: function(mouseButton) {
      if (mouseButton === Qt.RightButton) root.syncNow()
      else if (mouseButton === Qt.MiddleButton) root.openApp()
      else root.togglePopup()
    }
  }

  PopupCard {
    id: popup
    anchorItem: root
    bar: root.bar
    owner: root
    open: root.popupOpen
    contentWidth: popup.fittedContentWidth(Style.space(340))
    contentHeight: popup.fittedContentHeight(column.implicitHeight, Style.space(560))

    Column {
      id: column
      width: parent.width
      spacing: Style.space(8)

      Item {
        width: parent.width
        height: Math.max(titleText.implicitHeight, stateText.implicitHeight)

        Text {
          id: titleText
          textFormat: Text.PlainText
          anchors.left: parent.left
          anchors.verticalCenter: parent.verticalCenter
          text: strings.t("popup.title")
          color: Commons.Color.popups.text
          font.family: Style.font.family
          font.pixelSize: Style.font.subtitle
          font.bold: true
        }

        Text {
          id: stateText
          textFormat: Text.PlainText
          anchors.right: parent.right
          anchors.verticalCenter: parent.verticalCenter
          text: root.statusText()
          color: Commons.Color.popups.text
          opacity: root.alerting ? 1 : 0.72
          font.family: Style.font.family
          font.pixelSize: Style.font.bodySmall
        }
      }

      Text {
        textFormat: Text.PlainText
        width: parent.width
        text: root.lastSyncText()
        color: Commons.Color.popups.text
        opacity: 0.72
        font.family: Style.font.family
        font.pixelSize: Style.font.bodySmall
        elide: Text.ElideRight
      }

      Text {
        textFormat: Text.PlainText
        width: parent.width
        visible: root.pendingText().length > 0
        text: root.pendingText()
        color: Commons.Color.popups.text
        opacity: 0.72
        font.family: Style.font.family
        font.pixelSize: Style.font.bodySmall
      }

      Text {
        textFormat: Text.PlainText
        width: parent.width
        visible: root.statusData !== null && root.statusData.error.length > 0
        text: root.statusData ? root.statusData.error : ""
        color: Commons.Color.urgent
        font.family: Style.font.family
        font.pixelSize: Style.font.bodySmall
        wrapMode: Text.Wrap
      }

      Text {
        textFormat: Text.PlainText
        width: parent.width
        visible: root.commandError.length > 0 && root.statusKey !== "notRunning"
        text: root.errorLabel()
        color: Commons.Color.urgent
        font.family: Style.font.family
        font.pixelSize: Style.font.bodySmall
        wrapMode: Text.Wrap
      }

      Row {
        width: parent.width
        spacing: Style.space(6)

        Button {
          iconText: "\u{F0450}"
          text: strings.t("action.sync")
          foreground: Commons.Color.popups.text
          fontFamily: Style.font.family
          fontSize: Style.font.bodySmall
          iconSize: Style.font.bodySmall
          tooltipText: strings.t("action.sync")
          onClicked: root.syncNow()
        }

        Button {
          iconText: "\u{F03CC}"
          text: strings.t("action.open")
          foreground: Commons.Color.popups.text
          fontFamily: Style.font.family
          fontSize: Style.font.bodySmall
          iconSize: Style.font.bodySmall
          tooltipText: strings.t("action.open")
          onClicked: root.openApp()
        }
      }

      Rectangle {
        width: parent.width
        height: 1
        color: Commons.Color.popups.text
        opacity: 0.16
      }

      TextField {
        id: inputField
        width: parent.width
        placeholderText: strings.t("input.placeholder")
        foreground: Commons.Color.popups.text
        font.family: Style.font.family
        onAccepted: root.addItem()
      }

      Row {
        width: parent.width
        spacing: Style.space(6)

        Button {
          iconText: "\u{F0131}"
          text: strings.t("input.task")
          selected: root.newIsTask
          bordered: true
          foreground: Commons.Color.popups.text
          fontFamily: Style.font.family
          fontSize: Style.font.bodySmall
          iconSize: Style.font.bodySmall
          tooltipText: strings.t("input.task")
          onClicked: root.newIsTask = !root.newIsTask
        }

        Button {
          iconText: "\u{F0415}"
          text: strings.t("input.add")
          foreground: Commons.Color.popups.text
          fontFamily: Style.font.family
          fontSize: Style.font.bodySmall
          iconSize: Style.font.bodySmall
          tooltipText: strings.t("input.add")
          onClicked: root.addItem()
        }

        Text {
          textFormat: Text.PlainText
          visible: root.defaultGroupTitle.length > 0
          text: strings.t("input.group").arg(root.defaultGroupTitle)
          color: Commons.Color.popups.text
          opacity: 0.62
          font.family: Style.font.family
          font.pixelSize: Style.font.bodySmall
          elide: Text.ElideRight
          width: Math.max(0, parent.width - parent.children[0].width - parent.children[1].width - Style.space(16))
        }
      }

      Text {
        textFormat: Text.PlainText
        width: parent.width
        visible: root.items.length === 0
        text: strings.t("list.empty")
        color: Commons.Color.popups.text
        opacity: 0.62
        font.family: Style.font.family
        font.pixelSize: Style.font.bodySmall
      }

      Flickable {
        id: listFlick
        width: parent.width
        visible: root.items.length > 0
        height: Math.min(contentHeight, Style.space(260))
        contentWidth: width
        contentHeight: listColumn.implicitHeight
        clip: true
        boundsBehavior: Flickable.StopAtBounds

        Column {
          id: listColumn
          width: listFlick.width
          spacing: Style.space(6)

          Repeater {
            model: root.items

            delegate: Rectangle {
              id: row
              required property var modelData
              readonly property bool editing: root.editingId === modelData.id
              readonly property bool confirming: root.confirmDeleteId === modelData.id
              readonly property bool isTask: modelData.type === "task" || modelData.type === "completed_task"

              width: listColumn.width
              height: editing ? editRow.implicitHeight + Style.space(6) : (confirming ? confirmRow.implicitHeight + Style.space(6) : itemLine.height + Style.space(6))
              color: "transparent"

              Item {
                id: itemLine
                visible: !row.editing && !row.confirming
                width: parent.width
                height: Math.max(rowText.implicitHeight, rowActions.implicitHeight)

                Button {
                  id: toggleButton
                  visible: row.isTask
                  anchors.left: parent.left
                  anchors.verticalCenter: parent.verticalCenter
                  iconText: row.modelData.completed ? "\u{F0135}" : "\u{F0131}"
                  foreground: Commons.Color.popups.text
                  fontFamily: Style.font.family
                  fontSize: Style.font.body
                  iconSize: Style.font.body
                  horizontalPadding: Style.space(2)
                  tooltipText: row.modelData.completed ? strings.t("list.markIncomplete") : strings.t("list.markComplete")
                  onClicked: root.setCompleted(row.modelData, !row.modelData.completed)
                }

                Text {
                  id: rowText
                  textFormat: Text.PlainText
                  anchors.left: parent.left
                  anchors.leftMargin: row.isTask ? Style.space(30) : 0
                  anchors.right: rowActions.left
                  anchors.rightMargin: Style.space(6)
                  anchors.verticalCenter: parent.verticalCenter
                  text: row.modelData.text
                  color: Commons.Color.popups.text
                  opacity: row.modelData.completed ? 0.55 : 1
                  font.family: Style.font.family
                  font.pixelSize: Style.font.body
                  font.strikeout: row.modelData.completed
                  wrapMode: Text.Wrap
                }

                Row {
                  id: rowActions
                  anchors.right: parent.right
                  anchors.verticalCenter: parent.verticalCenter
                  spacing: Style.space(2)

                  Button {
                    iconText: "\u{F03EB}"
                    foreground: Commons.Color.popups.text
                    fontFamily: Style.font.family
                    fontSize: Style.font.bodySmall
                    iconSize: Style.font.bodySmall
                    horizontalPadding: Style.space(4)
                    tooltipText: strings.t("list.edit")
                    onClicked: root.beginEdit(row.modelData)
                  }

                  Button {
                    iconText: "\u{F01B4}"
                    foreground: Commons.Color.popups.text
                    fontFamily: Style.font.family
                    fontSize: Style.font.bodySmall
                    iconSize: Style.font.bodySmall
                    horizontalPadding: Style.space(4)
                    tooltipText: strings.t("list.delete")
                    onClicked: root.askDelete(row.modelData.id)
                  }
                }
              }

              Row {
                id: editRow
                visible: row.editing
                width: parent.width
                spacing: Style.space(4)

                TextField {
                  id: editField
                  width: parent.width - editSave.implicitWidth - editCancel.implicitWidth - parent.spacing * 2
                  text: row.modelData.text
                  foreground: Commons.Color.popups.text
                  font.family: Style.font.family
                  onAccepted: root.saveEdit(row.modelData.id, text)
                }

                Button {
                  id: editSave
                  iconText: "\u{F0135}"
                  foreground: Commons.Color.popups.text
                  fontFamily: Style.font.family
                  fontSize: Style.font.bodySmall
                  iconSize: Style.font.bodySmall
                  horizontalPadding: Style.space(4)
                  tooltipText: strings.t("list.save")
                  onClicked: root.saveEdit(row.modelData.id, editField.text)
                }

                Button {
                  id: editCancel
                  iconText: "\u{2715}"
                  foreground: Commons.Color.popups.text
                  fontFamily: Style.font.family
                  fontSize: Style.font.bodySmall
                  iconSize: Style.font.bodySmall
                  horizontalPadding: Style.space(4)
                  tooltipText: strings.t("list.cancel")
                  onClicked: root.cancelEdit()
                }
              }

              Row {
                id: confirmRow
                visible: row.confirming
                width: parent.width
                spacing: Style.space(4)

                Text {
                  textFormat: Text.PlainText
                  anchors.verticalCenter: parent.verticalCenter
                  text: strings.t("list.confirmDelete")
                  color: Commons.Color.popups.text
                  font.family: Style.font.family
                  font.pixelSize: Style.font.bodySmall
                }

                Button {
                  text: strings.t("list.confirmDeleteAction")
                  foreground: Commons.Color.popups.text
                  fontFamily: Style.font.family
                  fontSize: Style.font.bodySmall
                  iconSize: Style.font.bodySmall
                  horizontalPadding: Style.space(6)
                  onClicked: root.deleteItem(row.modelData.id)
                }

                Button {
                  text: strings.t("list.cancel")
                  foreground: Commons.Color.popups.text
                  fontFamily: Style.font.family
                  fontSize: Style.font.bodySmall
                  iconSize: Style.font.bodySmall
                  horizontalPadding: Style.space(6)
                  onClicked: root.cancelDelete()
                }
              }
            }
          }
        }
      }
    }
  }
}
