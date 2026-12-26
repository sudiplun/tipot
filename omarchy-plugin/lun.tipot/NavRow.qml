import QtQuick
import qs.Commons
import qs.Commons as Commons

Rectangle {
  id: root

  property string title: ""
  property string trailing: ""
  property string dotColor: ""
  property bool selected: false
  readonly property color foreground: Commons.Color.popups.text

  signal clicked()

  height: Style.space(30)
  radius: Style.cornerRadius
  activeFocusOnTab: true
  color: root.selected ? Style.selectedFillFor(root.foreground, Commons.Color.accent)
    : (mouse.containsMouse ? Style.hoverFillFor(root.foreground, Commons.Color.accent) : "transparent")
  border.width: root.activeFocus ? 1 : 0
  border.color: Commons.Color.accent

  Keys.onReturnPressed: root.clicked()
  Keys.onEnterPressed: root.clicked()
  Keys.onSpacePressed: root.clicked()

  Rectangle {
    id: dot
    anchors.left: parent.left
    anchors.leftMargin: Style.space(8)
    anchors.verticalCenter: parent.verticalCenter
    width: Style.space(8)
    height: width
    radius: width / 2
    color: root.dotColor !== "" ? root.dotColor : "transparent"
    border.width: root.dotColor !== "" ? 0 : 1
    border.color: Style.normalStateColor(root.foreground, Commons.Color.accent)
  }

  PlainText {
    anchors.left: dot.right
    anchors.leftMargin: Style.space(8)
    anchors.right: count.left
    anchors.rightMargin: Style.space(6)
    anchors.verticalCenter: parent.verticalCenter
    text: root.title
    font.bold: root.selected
  }

  PlainText {
    id: count
    anchors.right: parent.right
    anchors.rightMargin: Style.space(8)
    anchors.verticalCenter: parent.verticalCenter
    text: root.trailing
    opacity: 0.7
    font.pixelSize: Style.font.caption
  }

  MouseArea {
    id: mouse
    anchors.fill: parent
    hoverEnabled: true
    cursorShape: Qt.PointingHandCursor
    onClicked: root.clicked()
  }
}
