import QtQuick
import qs.Commons
import qs.Commons as Commons

Item {
  id: root

  required property var widget
  required property var strings
  readonly property Item focusTarget: composer.input
  readonly property color ruleColor: Qt.alpha(Commons.Color.popups.text, 0.16)
  readonly property bool online: root.widget.statusKey !== "notRunning"
  property bool followEnd: true
  property real keptY: 0

  function placeList() {
    var end = noteList.contentHeight - noteList.height
    noteList.contentY = Math.max(0, root.followEnd ? end : Math.min(root.keptY, end))
  }

  function handleKey(event) {
    var alt = event.modifiers & Qt.AltModifier
    var ctrl = event.modifiers & Qt.ControlModifier
    if (alt && (event.key === Qt.Key_Up || event.key === Qt.Key_Down)) {
      root.widget.stepGroup(event.key === Qt.Key_Down ? 1 : -1)
    } else if (ctrl && event.key === Qt.Key_T) {
      root.widget.newIsTask = !root.widget.newIsTask
    } else if (ctrl && event.key === Qt.Key_R) {
      root.widget.syncNow()
    } else {
      return
    }
    event.accepted = true
  }

  Keys.onPressed: function(event) {
    root.handleKey(event)
    if (!event.accepted && event.key === Qt.Key_Escape) {
      root.widget.close()
      event.accepted = true
    }
  }

  Connections {
    target: root.widget
    function onItemRowsChanged() { Qt.callLater(root.placeList) }
    function onSelectedGroupIdChanged() {
      root.followEnd = true
      composer.input.forceActiveFocus()
    }
    function onNoteAdded() {
      composer.text = ""
      root.followEnd = true
    }
    function onEditingIdChanged() { if (root.widget.editingId === "") composer.input.forceActiveFocus() }
  }

  Column {
    anchors.centerIn: parent
    visible: !root.online
    width: Math.min(parent.width, Style.space(320))
    spacing: Style.space(10)

    PlainText {
      width: parent.width
      horizontalAlignment: Text.AlignHCenter
      text: root.strings.t("status.notRunning")
      font.pixelSize: Style.font.subtitle
      font.bold: true
    }

    PlainText {
      width: parent.width
      horizontalAlignment: Text.AlignHCenter
      wrapMode: Text.Wrap
      text: root.strings.t("panel.startHint")
      opacity: 0.7
    }

    IconButton {
      anchors.horizontalCenter: parent.horizontalCenter
      text: root.strings.t("action.open")
      bordered: true
      onClicked: root.widget.openApp()
    }
  }

  Row {
    id: columns
    anchors.fill: parent
    visible: root.online
    spacing: Style.space(12)

    Item {
      id: sidebar
      width: Math.round(Math.min(Style.space(190), root.width * 0.24))
      height: parent.height

      PlainText {
        id: appTitle
        width: parent.width
        height: Style.space(26)
        verticalAlignment: Text.AlignVCenter
        leftPadding: Style.space(8)
        text: root.strings.t("popup.title")
        font.pixelSize: Style.font.subtitle
        font.bold: true
      }

      ListView {
        anchors.top: appTitle.bottom
        anchors.topMargin: Style.space(6)
        anchors.bottom: footer.top
        anchors.bottomMargin: Style.space(8)
        width: parent.width
        clip: true
        spacing: Style.space(2)
        boundsBehavior: Flickable.StopAtBounds
        model: root.widget.categoryRows

        delegate: NavRow {
          required property var modelData
          width: ListView.view.width
          title: modelData.title
          dotColor: modelData.color
          trailing: modelData.count > 0 ? Commons.I18n.formatNumber(modelData.count) : ""
          selected: modelData.id === root.widget.selectedCategoryId
          onClicked: root.widget.selectCategory(modelData.id)
        }
      }

      Column {
        id: footer
        anchors.bottom: parent.bottom
        width: parent.width
        spacing: Style.space(4)

        Row {
          width: parent.width
          leftPadding: Style.space(8)
          spacing: Style.space(8)

          Rectangle {
            anchors.verticalCenter: stateText.verticalCenter
            width: Style.space(8)
            height: width
            radius: width / 2
            color: root.widget.alerting ? Commons.Color.urgent
              : (root.widget.statusKey === "synced" ? Commons.Color.accent : Commons.Color.popups.text)
            opacity: root.widget.muted ? 0.6 : 1
          }

          PlainText {
            id: stateText
            width: parent.width - Style.space(24)
            text: root.strings.t("status." + root.widget.statusKey)
            color: root.widget.alerting ? Commons.Color.urgent : Commons.Color.popups.text
          }
        }

        PlainText {
          width: parent.width
          leftPadding: Style.space(8)
          visible: text !== ""
          wrapMode: Text.Wrap
          maximumLineCount: 4
          text: root.widget.statusDetail
          color: root.widget.alerting ? Commons.Color.urgent : Commons.Color.popups.text
          opacity: root.widget.alerting ? 1 : 0.7
          font.pixelSize: Style.font.caption
        }

        Row {
          spacing: Style.space(4)

          IconButton {
            visible: root.widget.signedIn
            iconText: "\u{F0450}"
            tooltipText: root.strings.t("action.sync")
            onClicked: root.widget.syncNow()
          }

          IconButton {
            iconText: "\u{F03CC}"
            tooltipText: root.strings.t("action.open")
            onClicked: root.widget.openApp()
          }
        }
      }
    }

    Rectangle {
      width: 1
      height: parent.height
      color: root.ruleColor
    }

    Item {
      id: middle
      width: Math.round(Math.min(Style.space(240), root.width * 0.28))
      height: parent.height

      PlainText {
        id: groupsTitle
        anchors.left: parent.left
        anchors.right: addGroup.left
        height: Style.space(26)
        verticalAlignment: Text.AlignVCenter
        leftPadding: Style.space(8)
        text: root.widget.selectedCategoryTitle
        font.pixelSize: Style.font.subtitle
        font.bold: true
      }

      IconButton {
        id: addGroup
        anchors.right: parent.right
        anchors.verticalCenter: groupsTitle.verticalCenter
        iconText: "\u{F0415}"
        tooltipText: root.strings.t("action.newGroup")
        onClicked: root.widget.createGroup()
      }

      ListView {
        id: groupList
        anchors.top: groupsTitle.bottom
        anchors.topMargin: Style.space(6)
        anchors.bottom: parent.bottom
        width: parent.width
        clip: true
        spacing: Style.space(2)
        boundsBehavior: Flickable.StopAtBounds
        model: root.widget.categoryGroups
        currentIndex: root.widget.categoryGroups.findIndex(function(group) { return group.id === root.widget.selectedGroupId })
        onCurrentIndexChanged: if (currentIndex >= 0) positionViewAtIndex(currentIndex, ListView.Contain)

        delegate: NavRow {
          required property var modelData
          width: ListView.view.width
          title: modelData.title !== "" ? modelData.title : root.strings.t("list.untitledGroup")
          dotColor: modelData.color
          selected: modelData.id === root.widget.selectedGroupId
          onClicked: root.widget.selectGroup(modelData.id)
        }

        PlainText {
          anchors.centerIn: parent
          width: parent.width
          horizontalAlignment: Text.AlignHCenter
          visible: root.widget.loaded && root.widget.categoryGroups.length === 0
          text: root.strings.t("list.noGroup")
          opacity: 0.7
        }
      }
    }

    Rectangle {
      width: 1
      height: parent.height
      color: root.ruleColor
    }

    Item {
      width: Math.max(0, columns.width - sidebar.width - middle.width - 2 - columns.spacing * 4)
      height: parent.height

      PlainText {
        id: notesTitle
        width: parent.width
        height: Style.space(26)
        verticalAlignment: Text.AlignVCenter
        text: root.widget.selectedGroupTitle
        font.pixelSize: Style.font.subtitle
        font.bold: true
      }

      Flickable {
        id: noteList
        anchors.top: notesTitle.bottom
        anchors.topMargin: Style.space(6)
        anchors.bottom: notice.top
        anchors.bottomMargin: Style.space(6)
        width: parent.width
        clip: true
        boundsBehavior: Flickable.StopAtBounds
        contentHeight: Math.max(noteList.height, noteColumn.height)
        onMovementEnded: {
          root.followEnd = noteList.atYEnd
          root.keptY = noteList.contentY
        }
        onContentHeightChanged: root.placeList()
        onHeightChanged: root.placeList()

        Column {
          id: noteColumn
          width: noteList.width
          y: Math.max(0, noteList.height - noteColumn.height)

          Repeater {
            model: root.widget.itemRows

            delegate: NoteRow {
              width: noteColumn.width
              widget: root.widget
              strings: root.strings
            }
          }
        }
      }

      PlainText {
        anchors.centerIn: noteList
        width: parent.width
        horizontalAlignment: Text.AlignHCenter
        wrapMode: Text.Wrap
        visible: root.widget.itemsLoaded && root.widget.itemRows.length === 0
        text: root.widget.selectedGroupId === "" ? root.strings.t("list.start") : root.strings.t("list.empty")
        opacity: 0.7
      }

      Row {
        id: notice
        anchors.bottom: composerRow.top
        anchors.bottomMargin: root.widget.noticeText !== "" ? Style.space(6) : 0
        width: parent.width
        height: root.widget.noticeText !== "" ? implicitHeight : 0
        visible: height > 0
        spacing: Style.space(8)

        PlainText {
          anchors.verticalCenter: parent.verticalCenter
          width: Math.min(implicitWidth, parent.width - (undo.visible ? undo.width + parent.spacing : 0))
          wrapMode: Text.Wrap
          text: root.widget.noticeText
          color: root.widget.commandError !== "" ? Commons.Color.urgent : Commons.Color.popups.text
        }

        IconButton {
          id: undo
          visible: root.widget.commandError === "" && root.widget.undoId !== ""
          text: root.strings.t("action.undo")
          bordered: true
          onClicked: root.widget.undoTrash()
        }
      }

      Row {
        id: composerRow
        anchors.bottom: parent.bottom
        width: parent.width
        spacing: Style.space(4)

        IconButton {
          id: taskButton
          anchors.bottom: parent.bottom
          iconText: root.widget.newIsTask ? "\u{F0135}" : "\u{F0131}"
          selected: root.widget.newIsTask
          tooltipText: root.widget.newIsTask ? root.strings.t("input.makeNote") : root.strings.t("input.makeTask")
          onClicked: {
            root.widget.newIsTask = !root.widget.newIsTask
            composer.input.forceActiveFocus()
          }
        }

        NoteField {
          id: composer
          width: parent.width - taskButton.width - addButton.width - parent.spacing * 2
          placeholder: root.widget.newIsTask ? root.strings.t("input.task") : root.strings.t("input.note")
          onAccepted: root.widget.addItem(composer.text)
          onCancelled: root.widget.close()
          onKeyPressed: function(event) { root.handleKey(event) }
        }

        IconButton {
          id: addButton
          anchors.bottom: parent.bottom
          iconText: "\u{F048A}"
          tooltipText: root.strings.t("input.add")
          onClicked: root.widget.addItem(composer.text)
        }
      }
    }
  }
}
