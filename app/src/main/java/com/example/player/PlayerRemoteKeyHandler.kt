package com.example.player

import android.view.KeyEvent

enum class PlayerRemoteKeyAction {
    NONE,
    TOGGLE_PLAY_PAUSE,
    PLAY,
    PAUSE,
    SEEK_BACKWARD_10S,
    SEEK_FORWARD_10S,
    NEXT_VIDEO,
    PREVIOUS_VIDEO,
    VOLUME_UP,
    VOLUME_DOWN,
    TOGGLE_MUTE,
    SHOW_CONTROLS,
    TOGGLE_CONTROLS,
    CLOSE_MODAL_OR_EXIT,
    STOP_AND_EXIT
}

/**
 * Pure key-mapping helper for Android TV D-pad remotes, hardware media buttons,
 * and Bluetooth/USB keyboards during video playback.
 */
fun resolvePlayerRemoteKeyAction(
    keyCode: Int,
    controlsVisible: Boolean,
    hasOpenModal: Boolean,
    isPlaying: Boolean,
    focusOnInteractiveControl: Boolean = false
): PlayerRemoteKeyAction {
    return when (keyCode) {
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE -> PlayerRemoteKeyAction.CLOSE_MODAL_OR_EXIT

        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE
        KeyEvent.KEYCODE_MEDIA_PLAY -> PlayerRemoteKeyAction.PLAY
        KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerRemoteKeyAction.PAUSE
        KeyEvent.KEYCODE_MEDIA_STOP -> PlayerRemoteKeyAction.STOP_AND_EXIT
        KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerRemoteKeyAction.SEEK_BACKWARD_10S
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerRemoteKeyAction.SEEK_FORWARD_10S
        KeyEvent.KEYCODE_MEDIA_NEXT -> PlayerRemoteKeyAction.NEXT_VIDEO
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PlayerRemoteKeyAction.PREVIOUS_VIDEO
        KeyEvent.KEYCODE_SPACE -> if (hasOpenModal) PlayerRemoteKeyAction.NONE else PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE

        KeyEvent.KEYCODE_M -> if (hasOpenModal) PlayerRemoteKeyAction.NONE else PlayerRemoteKeyAction.TOGGLE_MUTE

        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            if (hasOpenModal || focusOnInteractiveControl) {
                PlayerRemoteKeyAction.NONE
            } else if (!controlsVisible) {
                PlayerRemoteKeyAction.SHOW_CONTROLS
            } else {
                PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE
            }
        }

        KeyEvent.KEYCODE_DPAD_LEFT -> {
            if (hasOpenModal || focusOnInteractiveControl) {
                PlayerRemoteKeyAction.NONE
            } else {
                PlayerRemoteKeyAction.SEEK_BACKWARD_10S
            }
        }

        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (hasOpenModal || focusOnInteractiveControl) {
                PlayerRemoteKeyAction.NONE
            } else {
                PlayerRemoteKeyAction.SEEK_FORWARD_10S
            }
        }

        KeyEvent.KEYCODE_DPAD_UP -> {
            if (hasOpenModal || focusOnInteractiveControl) {
                PlayerRemoteKeyAction.NONE
            } else if (!controlsVisible) {
                PlayerRemoteKeyAction.SHOW_CONTROLS
            } else {
                PlayerRemoteKeyAction.VOLUME_UP
            }
        }

        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (hasOpenModal || focusOnInteractiveControl) {
                PlayerRemoteKeyAction.NONE
            } else if (!controlsVisible) {
                PlayerRemoteKeyAction.SHOW_CONTROLS
            } else {
                PlayerRemoteKeyAction.VOLUME_DOWN
            }
        }

        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_INFO -> if (hasOpenModal) PlayerRemoteKeyAction.NONE else PlayerRemoteKeyAction.TOGGLE_CONTROLS

        else -> PlayerRemoteKeyAction.NONE
    }
}
