# Third-party notices

Minecraft Transit Railway is by Jonathan Ho and contributors, under the MIT License (see `LICENSE`).
This fork builds on Gabor Wnuk's port to Minecraft 26.1. Its source is at
<https://github.com/MichaelJBigelow/Minecraft-Transit-Railway>.

The mod file also contains the work listed here. The licence texts named below are next to this file.
In the mod file, that is `META-INF/licenses/`. Most libraries are moved into the `org.mtr.libraries`
package, and classes the mod does not use are left out.

## LGPL-3.0 libraries

This mod uses the libraries below, which are covered by the GNU Lesser General Public License,
version 3 (`LGPL-3.0.txt`, which adds to `GPL-3.0.txt`). You may modify them and rebuild the mod
with your version, using the source linked above.

- **Elementa** 787, by EssentialGG. Not modified, apart from the packaging described above.
  Project: <https://github.com/EssentialGG/Elementa>.
  Source of this version:
  <https://repo.essential.gg/repository/maven-public/gg/essential/elementa/787/elementa-787-sources.jar>
- **UniversalCraft** 555, by EssentialGG. **Modified:** built for NeoForge from the sources of the
  Minecraft 26.4 Fabric release, with the `@Suppress("UNNECESSARY_SAFE_CALL")` line in `UMinecraft.kt`
  switched on. Project: <https://github.com/EssentialGG/UniversalCraft>.
  The modified source is in the mod file, at `META-INF/licenses/universalcraft-source.zip`.

## Apache-2.0 libraries

Full text: `Apache-2.0.txt`.

- Apache Commons IO. Copyright 2002-2026 The Apache Software Foundation
- Apache Log4j API, Core and SLF4J 2 Provider. Copyright 1999-2026 The Apache Software Foundation
- Error Prone annotations, by Google
- fastutil, by Sebastiano Vigna
- Gson, by Google
- JetBrains Java Annotations. Copyright 2000-2016 JetBrains s.r.o.
- JSpecify annotations, by The JSpecify Authors
- Kotlin standard library, by JetBrains s.r.o. and Kotlin contributors
- MessagePack for Java, by the MessagePack project
- OkHttp and Okio, by Square, Inc.
- picocli, by Remko Popma

Commons IO and Log4j include software developed at The Apache Software Foundation
(<https://www.apache.org/>).

OkHttp includes the Public Suffix List, under the Mozilla Public License 2.0
(<https://mozilla.org/MPL/2.0/>). Its source is at <https://publicsuffix.org/list/>.

## EPL-2.0 libraries

Full text: `EPL-2.0.txt`.

- **Eclipse Jetty** 11, by Mort Bay Consulting Pty Ltd and others. Also available under Apache-2.0.
  Source: <https://github.com/jetty/jetty.project>
- **Jakarta Servlet API** 5.0, by the Eclipse Project for Servlet. Also available under GPL-2.0 with the
  Classpath Exception. Source: <https://github.com/jakartaee/servlet>. Its own notice, which covers the
  bundled XML schemas, is `META-INF/NOTICE.md` in the mod file.

## MIT libraries

- Transport Simulation Core. Copyright (c) 2023 Jonathan Ho
- Occlusion Culling. Copyright (c) 2021 LogisticsCraft
- Obj. Copyright (c) 2008-2015 Marco Hutter - http://www.javagl.de (modified by this mod's build)
- SLF4J. Copyright (c) 2004-2022 QOS.ch Sarl (Switzerland)

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## BSD-2-Clause libraries

commonmark-java, included in Elementa:

Copyright (c) 2015, Robin Stocker
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this
  list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice,
  this list of conditions and the following disclaimer in the documentation
  and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

## Web pages

The resource pack creator page uses the packages listed with their licences in `website.txt`.

The system map page comes from Transport Simulation Core. It uses:

- Under the MIT License, whose text is above:
  - Angular. Copyright (c) Google LLC
  - Fluent UI System Icons. Copyright (c) 2020 Microsoft Corporation
  - Iconify. Copyright (c) 2021-PRESENT Vjacheslav Trushkin
  - PrimeNG. Copyright (c) 2016-2026 PrimeTek
  - PrimeUIX. Copyright (c) 2025 PrimeTek
  - three.js. Copyright (c) 2010-2026 three.js authors
  - Transloco. Copyright (c) 2019-2024 Netanel Basal, Shahar Kazaz, and Itay Oded
- Under Apache-2.0: Material Design Icons by Pictogrammers, and RxJS
- Under 0BSD: tslib. Copyright (c) Microsoft Corporation

## Fonts

These fonts are under the SIL Open Font License, version 1.1 (`OFL-1.1.txt`):

- Noto Sans. Copyright 2022 The Noto Project Authors
  (<https://github.com/notofonts/latin-greek-cyrillic>)
- Noto Sans SC and Noto Sans TC. (c) 2014-2021 Adobe (<http://www.adobe.com/>), with Reserved Font Name
  'Source'
- Noto Serif SC. (c) 2017-2023 Adobe (<http://www.adobe.com/>)
- Noto Serif TC. (c) 2017-2024 Adobe (<http://www.adobe.com/>)
- Masa Font (正風毛筆字體) Bold. Copyright (c) 2020, Chun yu Yao, with Reserved Font Name
  KouzanBrushFontGyousyo (<https://github.com/max32002/masafont>)
- JetBrains Mono, included in Elementa. Copyright 2020 The JetBrains Mono Project Authors
  (<https://github.com/JetBrains/JetBrainsMono>)
- Minecraft Seven Bold, included in Elementa. Copyright (c) 2020, ekain, with Reserved Font Name
  McSvnBold

Elementa also includes "Minecraft", Copyright (c) 2017 by Jacob Debono, whose font file says "Free for
Commercial Use", and "Minecraft Five" as a texture, which comes with no licence statement.
