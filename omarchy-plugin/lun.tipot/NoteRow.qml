import QtQuick
import qs.Commons
import qs.Commons as Commons

Item {
  id: root

  required property var modelData
  required property var widget
  required property var strings
  readonly property bool isHeader: root.modelData.header === true
  readonly property var item: root.isHeader ? null : root.modelData.item
  readonly property bool editing: !root.isHeader && root.widget.editingId === root.item.id
  readonly property bool isTask: !root.isHeader && root.item.type !== "text"
  readonly property bool completed: !root.isHeader && root.item.completed
  readonly property color bubbleFill: Qt.alpha(Commons.Color.popups.text, 0.10)

  height: root.isHeader ? day.implicitHeight + Style.space(14)
    : (root.editing ? editor.height : bubble.height) + Style.space(6)

  PlainText {
    id: day
    visible: root.isHeader
    anchors.horizontalCenter: parent.horizontalCenter
    anchors.bottom: parent.bottom
    anchors.bottomMargin: Style.space(6)
    text: root.isHeader ? root.modelData.title : ""
    opacity: 0.7
    font.pixelSize: Style.font.caption
  }

  HoverHandler {
    id: hover
  }

  Rectangle {
    id: bubble
    visible: !root.isHeader && !root.editing
    anchors.right: parent.right
    anchors.rightMargin: Style.space(4)
    width: Math.min(root.width * 0.76, Math.max(measure.implicitWidth + 1, time.implicitWidth) + body.x + Style.space(12))
    height: body.implicitHeight + Style.space(14)
    radius: Style.space(10)
    color: root.bubbleFill

    MouseArea {
      anchors.fill: parent
      onClicked: root.widget.beginEdit(root.item)
    }

    IconButton {
      id: check
      visible: root.isTask
      anchors.left: parent.left
      anchors.leftMargin: Style.space(4)
      anchors.top: parent.top
      anchors.topMargin: Style.space(3)
      iconText: root.completed ? "\u{F0135}" : "\u{F0131}"
      horizontalPadding: Style.space(3)
      verticalPadding: Style.space(2)
      tooltipText: root.completed ? root.strings.t("list.markIncomplete") : root.strings.t("list.markComplete")
      onClicked: root.widget.setCompleted(root.item, !root.completed)
    }

    PlainText {
      id: measure
      visible: false
      text: root.item ? root.item.text : ""
      font.pixelSize: Style.font.body
    }

    Column {
      id: body
      x: root.isTask ? check.width + Style.space(8) : Style.space(12)
      y: Style.space(7)
      width: bubble.width - body.x - Style.space(12)
      spacing: Style.space(2)

      PlainText {
        width: parent.width
        elide: Text.ElideNone
        wrapMode: Text.Wrap
        text: measure.text
        opacity: root.completed ? 0.6 : 1
        font.pixelSize: Style.font.body
        font.strikeout: root.completed
      }

      PlainText {
        id: time
        text: root.item ? root.widget.formatTime(root.widget.itemTime(root.item)) : ""
        opacity: 0.7
        font.pixelSize: Style.font.caption
      }
    }
  }

  Row {
    visible: bubble.visible && hover.hovered
    anchors.right: bubble.left
    anchors.rightMargin: Style.space(4)
    anchors.verticalCenter: bubble.verticalCenter

    IconButton {
      iconText: "\u{F018F}"
      focusable: false
      tooltipText: root.strings.t("list.copy")
      onClicked: root.widget.copyText(root.item.text)
    }

    IconButton {
      iconText: "\u{F03EB}"
      focusable: false
      tooltipText: root.strings.t("list.edit")
      onClicked: root.widget.beginEdit(root.item)
    }

    IconButton {
      iconText: "\u{F01B4}"
      focusable: false
      tooltipText: root.strings.t("list.trash")
      onClicked: root.widget.trashItem(root.item.id)
    }
  }

  Loader {
    id: editor
    active: root.editing
    anchors.right: parent.right
    anchors.rightMargin: Style.space(4)
    width: root.width * 0.9

    sourceComponent: Column {
      spacing: Style.space(4)

      NoteField {
        id: field
        width: parent.width
        text: root.item.text
        onAccepted: root.widget.saveEdit(root.item.id, field.text)
        onCancelled: root.widget.cancelEdit()
        Component.onCompleted: {
          field.input.forceActiveFocus()
          field.input.cursorPosition = field.input.length
        }
      }

      Row {
        anchors.right: parent.right
        spacing: Style.space(4)

        IconButton {
          text: root.strings.t("list.cancel")
          onClicked: root.widget.cancelEdit()
        }

        IconButton {
          text: root.strings.t("list.save")
          selected: true
          onClicked: root.widget.saveEdit(root.item.id, field.text)
        }
      }
    }
  }
}
