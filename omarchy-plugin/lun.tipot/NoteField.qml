import QtQuick
import QtQuick.Controls
import qs.Commons
import qs.Commons as Commons
import qs.Ui

BorderSurface {
  id: root

  property alias text: area.text
  property alias placeholder: area.placeholderText
  readonly property Item input: area
  readonly property color foreground: Commons.Color.popups.text
  readonly property real lineHeight: metrics.height

  signal accepted()
  signal cancelled()
  signal keyPressed(var event)

  implicitHeight: Math.min(area.implicitHeight, root.lineHeight * 6 + area.topPadding + area.bottomPadding)
  radius: Style.cornerRadius
  color: Style.controlFill(area.activeFocus, area.hovered, root.foreground, Commons.Color.accent)
  borderSpec: Border.controlSpec(area.activeFocus ? "focus" : (area.hovered ? "hover-cursor" : "normal"), root.foreground, Commons.Color.accent)

  FontMetrics {
    id: metrics
    font: area.font
  }

  Flickable {
    id: flick
    anchors.fill: parent
    clip: true
    boundsBehavior: Flickable.StopAtBounds

    TextArea.flickable: TextArea {
      id: area
      textFormat: TextEdit.PlainText
      wrapMode: TextEdit.Wrap
      color: root.foreground
      placeholderTextColor: Qt.alpha(root.foreground, 0.65)
      selectionColor: Style.selectionFillFor(root.foreground, Commons.Color.accent)
      selectedTextColor: root.foreground
      font.family: Style.font.family
      font.pixelSize: Style.font.body
      leftPadding: Style.spacing.controlPaddingX
      rightPadding: Style.spacing.controlPaddingX
      topPadding: Style.spacing.inputPaddingY
      bottomPadding: Style.spacing.inputPaddingY
      background: null

      Keys.priority: Keys.BeforeItem
      Keys.onPressed: function(event) {
        root.keyPressed(event)
        if (event.accepted) return
        var enter = event.key === Qt.Key_Return || event.key === Qt.Key_Enter
        if (enter && !(event.modifiers & Qt.ShiftModifier)) {
          root.accepted()
          event.accepted = true
        } else if (event.key === Qt.Key_Escape) {
          root.cancelled()
          event.accepted = true
        } else if (event.key === Qt.Key_Tab || event.key === Qt.Key_Backtab) {
          var next = area.nextItemInFocusChain(event.key === Qt.Key_Tab)
          if (next) next.forceActiveFocus()
          event.accepted = true
        }
      }
    }
  }
}
