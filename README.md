<div align="center">

<img src="./.github/assets/logo.png" alt="Mihon Autotranslate logo" title="Mihon Autotranslate logo" width="96"/>

# Mihon Autotranslate

### Read Japanese, Korean and Chinese manga in English, translated on your phone while you read
A fork of [Mihon](https://github.com/mihonapp/mihon). Pages never leave your device.

| Japanese | Korean | Chinese |
|:---:|:---:|:---:|
| <img src="./.github/assets/translate-ja.gif" alt="A Japanese page being translated bubble by bubble" width="260"/> | <img src="./.github/assets/translate-ko.gif" alt="A Korean page being translated bubble by bubble" width="260"/> | <img src="./.github/assets/translate-zh.gif" alt="A Chinese page being translated bubble by bubble" width="260"/> |

<sub>The Quality model at the speed of a phone with a Snapdragon 778G, including the time it takes to load. Recorded in an emulator and sped up to match the phone. Pages from <a href="https://www.peppercarrot.com/en/webcomic/ep06_The-Potion-Contest.html">Pepper&amp;Carrot</a> by David Revoy, <a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>, with the text translated by this app.</sub>

</div>

## What this fork adds

* **Live translation.** Speech bubbles are found, read and lettered in English one after the other, in every reading mode.
* **Offline and private.** Everything runs on the phone. Only the models are downloaded, once.
* **Two models.** *Quality* for good translations that know the rest of the page, *Fast* for slower devices.
* **English is left alone.** Series with `[English]` or `[ENG]` in their title aren't translated and load no models. This can be turned off.
* **Settings for all series or just one.** Settings → Translation has the defaults. The General tab of the reader's settings changes them for the open series only.
* **Translation progress** as a bar at the top of the page, which can be hidden or described in text.
* **Setup on first start**, where all of this can be picked before anything is downloaded.
* **History search** by `tag:shonen`, `group:araki`, `author:`, `artist:`, `source:` and title. Use quotes for several words (`tag:"slice of life"`) and `-` to leave something out (`-tag:romance`). `group:` looks at scanlators, authors, artists and group tags.
* **History sorting** by last read, title, chapter number or time spent reading, in both directions.

## Download

Get `mihon-autotranslate-arm64.apk` from the [releases](https://github.com/WhyNotYT/mihon-autotranslate/releases), then pick a translation model during the setup. Every series is translated from then on, unless its title says it's in English or you turn it off.

It installs next to Mihon as its own app. To bring your library along, create a backup in Mihon (Settings → Data and storage → Create backup) and restore it in this app.

*For 64-bit ARM phones and tablets with Android 8.0 or higher. The Fast model takes Android 9. The Quality model is meant for 6 GB of memory or more.*

## Tested devices

About how long the Quality model takes on real phones:

| Phone with | Loading the models | Reading the text | Translating the whole page |
|---|---|---|---|
| Snapdragon 778G | 1 s | 1 s | 3 s |
| Snapdragon 630 | 2 s | 3 s | 8 s |

The models are loaded when you start reading, not for every page. Pages with more text take longer.

## Models

| What it does | Model | License |
|---|---|---|
| Finds speech bubbles | [ascon-bubble](https://huggingface.co/drmzero/ascon-bubble) (tiny, int8) | Apache-2.0 |
| Finds lines of text, reads Chinese | [PP-OCRv6_manga](https://huggingface.co/Kellenok/PP-OCRv6_manga) | Apache-2.0 |
| Reads Japanese | [manga-ocr-charspot-v2-tiny](https://huggingface.co/muscgab/manga-ocr-charspot-v2-tiny) | Apache-2.0 |
| Reads Korean | [korean_PP-OCRv5_mobile_rec](https://huggingface.co/PaddlePaddle/korean_PP-OCRv5_mobile_rec_onnx) | Apache-2.0 |
| Translates (*Quality*) | [PLaMo 3 Translate 0.8B](https://huggingface.co/pfnet/plamo-3-translate-0.8b-GGUF) (Q4_0), run with [llama.cpp](https://github.com/ggml-org/llama.cpp) | [PLaMo Community License](https://huggingface.co/pfnet/plamo-3-translate-0.8b-GGUF) |
| Translates (*Fast*) | [Firefox Translations](https://github.com/mozilla/translations) for Japanese, Korean and Chinese, run with [Foxlet](https://github.com/yinvoke/foxlet-translate) | MPL-2.0 |

Built with PLaMo. The models aren't part of the app, which downloads them from their makers: about 610 MB for Quality and 170 MB for Fast. Their licenses apply to how you use them, and the PLaMo Community License limits commercial use.

## Everything Mihon does

* Local reading of content.
* A configurable reader with multiple viewers, reading directions and other settings.
* Tracker support: [MangaBaka](https://mangabaka.org), [MyAnimeList](https://myanimelist.net/), [AniList](https://anilist.co/), [Kitsu](https://kitsu.app/), [MangaUpdates](https://mangaupdates.com), [Shikimori](https://shikimori.one), [Bangumi](https://bgm.tv/), and [Hikka](https://hikka.io/) support.
* Categories to organize your library.
* Light and dark themes.
* Schedule updating your library for new chapters.
* Create backups locally to read offline or to your desired cloud service.
* Plus much more...

## Contributing

Please report problems with what this fork adds [here](https://github.com/WhyNotYT/mihon-autotranslate/issues) and not to Mihon. The rest of this section is Mihon's.

[Code of conduct](./CODE_OF_CONDUCT.md) · [Contributing guide](./CONTRIBUTING.md)

Pull requests are welcome. For major changes, please open an issue first to discuss what you would like to change.

Before reporting a new issue, take a look at the [FAQ](https://mihon.app/docs/faq/general), the [changelog](https://mihon.app/changelogs/) and the already opened [issues](https://github.com/mihonapp/mihon/issues); if you got any questions, join our [Discord server](https://discord.gg/mihon).


### Repositories

[![mihonapp/website - GitHub](https://github-stats-extended.vercel.app/api/pin/?username=mihonapp&repo=website&bg_color=161B22&text_color=c9d1d9&title_color=0877d2&icon_color=0877d2&border_radius=8&hide_border=true&description_lines_count=2)](https://github.com/mihonapp/website/)
[![mihonapp/bitmap.kt - GitHub](https://github-stats-extended.vercel.app/api/pin/?username=mihonapp&repo=bitmap.kt&bg_color=161B22&text_color=c9d1d9&title_color=0877d2&icon_color=0877d2&border_radius=8&hide_border=true&description_lines_count=2)](https://github.com/mihonapp/bitmap.kt/)

### Credits

Thank you to all the people who have contributed!

<a href="https://github.com/mihonapp/mihon/graphs/contributors">
    <img src="https://contrib.rocks/image?repo=mihonapp/mihon" alt="Mihon app contributors" title="Mihon app contributors" width="800"/>
</a>

### Disclaimer

The developer(s) of this application does not have any affiliation with the content providers available, and this application hosts zero content.

### License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>

</div>
