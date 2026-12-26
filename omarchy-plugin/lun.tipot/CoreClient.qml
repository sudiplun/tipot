import QtQuick
import Quickshell.Io

Item {
  id: root

  required property string path
  property int timeout: 10000
  property var queue: []
  property var current: null
  property int serial: 0
  readonly property bool busy: root.current !== null

  signal replied(string action, var request, var data)
  signal failed(string action, string code)

  function send(action, fields) {
    var request = Object.assign({}, fields || {}, { cmd: action })
    root.queue = root.queue.concat([request])
    root.pump()
  }

  function pump() {
    if (root.busy || root.queue.length === 0) return
    root.current = root.queue[0]
    root.queue = root.queue.slice(1)
    var socket = connection.createObject(root, { path: root.path, serial: ++root.serial })
    socket.connected = true
  }

  function finish(serial, raw) {
    if (!root.busy || root.serial !== serial) return
    var request = root.current
    root.current = null
    Qt.callLater(root.pump)
    if (raw === null) {
      root.queue = []
      root.failed(request.cmd, "unreachable")
      return
    }
    var data = null
    try {
      data = JSON.parse(raw)
    } catch (e) {
      data = null
    }
    if (data && data.ok === true) root.replied(request.cmd, request, data)
    else root.failed(request.cmd, data && typeof data.error === "string" ? data.error : "generic")
  }

  Component {
    id: connection

    Socket {
      id: socket
      property int serial: 0

      function done(raw) {
        deadline.stop()
        root.finish(socket.serial, raw)
        socket.destroy()
      }

      property Timer deadline: Timer {
        interval: root.timeout
        running: true
        onTriggered: socket.done(null)
      }

      parser: SplitParser {
        onRead: function(line) { socket.done(line) }
      }
      onConnectionStateChanged: {
        if (socket.connected) {
          socket.write(JSON.stringify(root.current) + "\n")
          socket.flush()
        } else {
          socket.done(null)
        }
      }
      onError: socket.done(null)
    }
  }
}
