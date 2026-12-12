#!/bin/sh
#
# Copyright 2026 Naofumi Fukue
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# JitPack でのビルド（jitpack.yml から実行する）。
#
# JitPack はマルチモジュールの成果物を com.github.<ユーザー>.<リポジトリ>:<モジュール>:<タグ> で配布する。
# Maven プラグインはプラグイン記述子の groupId・version が利用者の指定と一致しないと読み込めないため、
# ビルド前に groupId を JitPack の groupId に、version をタグ（またはコミット・ブランチ名）に書き換える。
#
# 環境変数（JitPack が設定する）: GROUP（com.github.<ユーザー>）, ARTIFACT（リポジトリ名）, VERSION（タグなど）

set -eu

ORIGINAL_GROUP_ID="io.github.naofum.md2doc4j"
GROUP_ID="${GROUP:-com.github.naofum}.${ARTIFACT:-md2doc4j}"

echo "md2doc4j: groupId ${ORIGINAL_GROUP_ID} -> ${GROUP_ID}, version -> ${VERSION:-(unchanged)}"

find . -name pom.xml -not -path '*/target/*' -not -path '*/src/it/*' \
    -exec sed -i "s#<groupId>${ORIGINAL_GROUP_ID}</groupId>#<groupId>${GROUP_ID}</groupId>#g" {} +

if [ -n "${VERSION:-}" ]; then
    sh ./mvnw -B -ntp org.codehaus.mojo:versions-maven-plugin:2.18.0:set -DnewVersion="${VERSION}" \
        -DgenerateBackupPoms=false -DprocessAllModules=true
fi

# テスト（GraalJS の描画・Maven の統合テストを含む）は時間がかかるため省略する
sh ./mvnw -B -ntp install -DskipTests
