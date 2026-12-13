@REM
@REM Copyright 2026 Naofumi Fukue
@REM
@REM Licensed under the Apache License, Version 2.0 (the "License");
@REM you may not use this file except in compliance with the License.
@REM You may obtain a copy of the License at
@REM
@REM     http://www.apache.org/licenses/LICENSE-2.0
@REM
@REM Unless required by applicable law or agreed to in writing, software
@REM distributed under the License is distributed on an "AS IS" BASIS,
@REM WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
@REM See the License for the specific language governing permissions and
@REM limitations under the License.
@REM

@echo off
rem md2doc4j launcher
rem
rem -XX:TieredStopAtLevel=1: GraalJS (Mermaid rendering) runs much faster on a short-lived JVM
rem when HotSpot only uses the C1 compiler. Override with JAVA_OPTS if needed.
rem All jars in lib\ are on the classpath: put plantuml-asl-<version>.jar there to render PlantUML.
setlocal
set "APP_HOME=%~dp0.."
if defined JAVA_HOME (set "JAVA_CMD=%JAVA_HOME%\bin\java") else (set "JAVA_CMD=java")
if not defined JAVA_OPTS set "JAVA_OPTS=-XX:TieredStopAtLevel=1"
"%JAVA_CMD%" %JAVA_OPTS% -cp "%APP_HOME%\lib\*" io.github.naofum.md2doc4j.cli.Md2DocxCommand %*
exit /b %ERRORLEVEL%
