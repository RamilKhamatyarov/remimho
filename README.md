# remimho

![Whiteboard Pong gameplay demo](docs/demo.gif)

## Whiteboard Pong Game

A unique twist on classic ping-pong with drawing capabilities

### Features

- Classic Pong gameplay
- Draw obstacles
- Speed and line thickness
- Score tracking
- Pause/resume

### Controls

- **Arrow Up/Down**: Move player paddle
- **Right Mouse Button**: Draw on the canvas
- **Space**: Pause/resume game

### Technical Stack

- **Language**: Kotlin 2.2.20
- **JVM**: Java 23
- **UI Framework**: VueJS
- **Dependency Injection**: Quarkus 3.28.2
- **Build System**: Gradle (Kotlin DSL)
- **Native compilation**: GraalVM

### Prerequisites

- JDK 21+
- Gradle 8.0+
- NodeJS v24.14.0+

### How to Run

1. Clone the repository
2. Build with Gradle
3. Run backend standalone
4. gradle build
5. gradle quarkusDev
6. Run frontend standalone
7. npm install
8. npm run frontend

Run the packaged JVM app without native compilation:

```powershell
java -jar .\build\quarkus-app\quarkus-run.jar
```

3D Tunnel is on by default: join a fresh room and select **3D Tunnel** before starting 2D play. To hide
it, start the JVM app with `"-Dremimho.tunnel.enabled=false"` before `-jar`.

### Native Build Configuration
#### 1. Required Software

- Visual Studio Build Tools 2022 (required for Windows native compilation)
- GraalVM 25 or later
- Gradle (handled by wrapper)
- JDK 21 or later
- NodeJS v24.14.0+


#### 2. Visual Studio Setup

1. Install **Visual Studio Community 2022** or **Build Tools for Visual Studio 2022**
2. Select components:
    - **MSVC v143 - VS 2022 C++ x64/x86 build tools (latest)**
    - **Windows 11 SDK (10.0.22621.0)** or later
    - **CMake tools for Visual Studio**

####  3: Set Up Build the Native Application Environment

**CRITICAL:** You must use the x64 Native Tools Command Prompt for Visual Studio:

1. Open **x64 Native Tools Command Prompt for VS 2022**
    - Press `Win + R` → Search for "x64 Native Tools Command Prompt"
    - Or navigate via Start Menu → Visual Studio 2022 → x64 Native Tools Command Prompt

2. Alternatively, set up environment manually:
```cmd
call "C:\Program Files\Microsoft Visual Studio\2022\Community\VC\Auxiliary\Build\vcvars64.bat"
```

####  4: Navigate to Project Directory

```cmd
cd D:\path\to\your\project\remimho
```

####  5: Build the native executable
```bash
   gradle clean build -Dquarkus.package.type=native
```

### Screenshot

![img.png](img.png)


