import QtQuick
import qs.Commons
import qs.Commons as Commons
import qs.Ui

Button {
  foreground: Commons.Color.popups.text
  fontFamily: Style.font.family
  fontSize: Style.font.bodySmall
  iconSize: Style.font.icon
  horizontalPadding: Style.space(6)
  verticalPadding: Style.space(4)
  focusable: true
}
