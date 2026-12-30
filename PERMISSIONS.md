# Android permissions

The current app declares `INTERNET` for Google Mobile Ads and online consent/ad requests.

The current Song Player uses Android's system document picker (`ACTION_OPEN_DOCUMENT`) to let the user choose an audio file. It does not need broad audio-storage permission for this flow.

The current source synthesizes guitar notes locally and does not implement microphone recording, so `RECORD_AUDIO` is not requested.

Review this file whenever app features or the Android manifest change.
