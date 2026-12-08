//go:build tools

// gomobile bind needs golang.org/x/mobile/bind in this module (it builds the Android library in CI).
package tools

import _ "golang.org/x/mobile/bind"
