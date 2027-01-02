import QtQuick
import Quickshell
import Quickshell.Wayland
import qs.Commons
import qs.Commons as Commons
import qs.Ui

PanelWindow {
  id: root

  required property var widget
  required property Component content
  property bool open: false
  readonly property var bar: root.widget.bar
  readonly property var anchorWindow: root.widget.QsWindow.window

  screen: root.anchorWindow ? root.anchorWindow.screen : null
  visible: root.open
  color: "transparent"
  exclusionMode: ExclusionMode.Ignore
  WlrLayershell.namespace: "tipot"
  WlrLayershell.layer: WlrLayer.Overlay
  WlrLayershell.keyboardFocus: root.open ? WlrKeyboardFocus.Exclusive : WlrKeyboardFocus.None

  anchors {
    top: true
    bottom: true
    left: true
    right: true
  }

  function focusContent() {
    if (root.open && loader.item) loader.item.focusTarget.forceActiveFocus()
  }

  onOpenChanged: {
    if (root.open) {
      loader.active = true
      Qt.callLater(root.focusContent)
    }
    if (!root.bar) return
    if (root.open) root.bar.requestPopout(root.widget)
    else if (root.bar.activePopout === root.widget) root.bar.releasePopout(root.widget)
  }

  MouseArea {
    anchors.fill: parent
    acceptedButtons: Qt.AllButtons
    onClicked: root.widget.close()
  }

  BorderSurface {
    id: card
    anchors.centerIn: parent
    width: Math.round(Math.min(Style.space(1000), root.width - Style.gapsOut * 2))
    height: Math.round(Math.min(Style.space(600), root.height - Style.gapsOut * 2))
    color: Commons.Color.popups.background
    borderSpec: Border.surfaceSpec("popups", "border", Commons.Color.popups.border, Math.max(1, Style.space(2)))
    padding: Style.spacing.popupPadding
    radius: Style.cornerRadius

    MouseArea {
      anchors.fill: parent
      acceptedButtons: Qt.AllButtons
    }

    Loader {
      id: loader
      active: false
      focus: true
      anchors.fill: parent
      anchors.topMargin: card.contentTopInset
      anchors.rightMargin: card.contentRightInset
      anchors.bottomMargin: card.contentBottomInset
      anchors.leftMargin: card.contentLeftInset
      LayoutMirroring.enabled: Commons.I18n.rightToLeft
      LayoutMirroring.childrenInherit: true
      sourceComponent: root.content
    }
  }
}
