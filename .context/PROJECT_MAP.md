# Project: RpaAPP
_llm_extractor v3.0 · 2026-12-22 14:48 · 24 files · ~8,380 tokens_

> **How to read:** comments and import/using/package lines are stripped; files marked `[sig]` show signatures only: `{ … }` / `...` = body omitted; `[omitted]` = exists in the project but left out (token budget); `***` = redacted secret.

## Overview
**Stack:** Next.js 16, React 19, Tailwind, TypeScript, Framer Motion, Axios
**Files:** tsx 34, java 32, ts 10, css 7, json 4, yaml 3, rust 3, md 2, dockerfile 2, js 2, xml 1, properties 1, toml 1
**Manifests:**
- `nexus-rpa-ui/package.json` — scripts: dev=`next dev -p 3644` | build=`next build` | build:desktop=`cross-env NEXUS_TARGET=desktop next build` | start=`next start -p 3644` | lint=`eslint` | tauri=`tauri` | desktop:dev=`tauri dev` | desktop:build=`tauri build` · deps: @tauri-apps/api@2.12.1, @tauri-apps/plugin-dialog@2.8.1, @tauri-apps/plugin-fs@2.6.0, axios@1.20.0, framer-motion@14.0.0, lucide-react@1.52.0, next@16.3.8, react@19.2.8, react-dom@19.2.8 · devDeps: @tailwindcss/postcss, @tauri-apps/cli, @types/node, @types/react, @types/react-dom, cross-env, eslint, eslint-config-next, tailwindcss, typescript

### API endpoints
- **AuthController**: POST /api/v1/auth/login (login) · POST /api/v1/auth/register (register) · GET /api/v1/auth/users (getAllUsers) · DELETE /api/v1/auth/users/{username} (deleteUser)
- **RpaController**: POST /api/v1/rpa/record/start (startRecording) · POST /api/v1/rpa/record/stop (stopRecording) · GET /api/v1/rpa/record/single-click (captureSingleClick) · POST /api/v1/rpa/templates (saveTemplate) · GET /api/v1/rpa/templates (getTemplates) · GET /api/v1/rpa/templates/all (getAllSystemTemplates) · DELETE /api/v1/rpa/templates/{id} (deleteTemplate) · GET /api/v1/rpa/agent (getAgentInfo) · GET /api/v1/rpa/whoami (whoAmI) · POST /api/v1/rpa/play/{templateName} (playTemplate) · POST /api/v1/rpa/play/batch/{templateName} (playBatchTemplate) · GET /api/v1/rpa/play/status (getPlaybackStatus) · DELETE /api/v1/rpa/play/queue/{jobId} (cancelQueuedJob) · POST /api/v1/rpa/play/pause (pausePlayback) · POST /api/v1/rpa/play/resume (resumePlayback) · POST /api/v1/rpa/play/stop (stopPlayback) · POST /api/v1/rpa/templates/{id}/dispatch/{targetUsername} (dispatchTemplate)

### Front routes
- pages: `/` · `/web` · `/web/dashboard` · `/web/login`

### Data models
StepEntity, TemplateEntity, UserEntity

## Structure
```
RpaAPP/
  .github/workflows/ (1 files omitted)
  RPA/
    src/
      main/
        java/com/nexus/RPA/
          config/ (2 files omitted)
          controller/
            AuthController.java [sig]
            RpaController.java [sig]
          dto/ (2 files omitted)
          entity/
            StepEntity.java
            TemplateEntity.java
            UserEntity.java
          repository/ (3 files omitted)
          security/
            CustomUserDetailsService.java [sig]
            JwtAuthFilter.java [omitted]
            JwtUtil.java [omitted]
            SecurityConfig.java [omitted]
          service/
            ExcelPartsCopier.java [sig]
            ImageMatcher.java [sig]
            RecordingService.java [sig]
            RpaContextManager.java [sig]
            ScreenEye.java [sig]
            TemplateService.java [sig]
            WindowsKeyTyper.java [sig]
            PlaybackService.java [omitted]
            RobotActionExecutor.java [omitted]
          NexusRpaApplication.java [sig]
        resources/ (2 files omitted)
      test/java/com/nexus/RPA/ (6 files omitted)
    pom.xml [omitted]
  nexus-rpa-ui/
    src-tauri/
      capabilities/ (1 files omitted)
      src/
        main.rs
        lib.rs [omitted]
      Cargo.toml [omitted]
      build.rs [omitted]
      tauri.conf.json [omitted]
    src/
      api/proxy/[...path]/
        route.ts [sig]
      app/
        web/ (6 files omitted)
        layout.tsx [sig]
        page.tsx [sig]
        Dashboard.module.css [omitted]
        globals.css [omitted]
        nexus-luxe.css [omitted]
      components/ (27 files omitted)
      contexts/ (1 files omitted)
      hooks/ (2 files omitted)
      orchestrator/ (3 files omitted)
      services/
        api.ts [sig]
        indicators.ts [sig]
        runSettings.ts
        webApi.ts [sig]
      types/
        index.ts
    README.md
    … +7 files omitted
  AGENTS.md [omitted]
  Dockerfile.api [omitted]
```

## Files

### RPA/src/main/java/com/nexus/RPA/NexusRpaApplication.java · signatures only
```java
@SpringBootApplication
public class NexusRpaApplication {
    public static void main(String[] args) { … }

    private static void ensureDedicatedDatabaseExists() { … }
}
```

### RPA/src/main/java/com/nexus/RPA/controller/AuthController.java · signatures only
```java
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final TemplateRepository templateRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthController(AuthenticationManager authenticationManager, UserDetailsService userDetailsService, JwtUtil jwtUtil, UserRepository userRepository, TemplateRepository templateRepository, PasswordEncoder passwordEncoder) { … }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) { … }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest request) { … }

    @GetMapping("/users")
    public ResponseEntity<List<String>> getAllUsers() { … }

    @DeleteMapping("/users/{username}")
    @Transactional
    public ResponseEntity<?> deleteUser(@PathVariable String username) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/controller/RpaController.java · signatures only
```java
@RestController
@RequestMapping("/api/v1/rpa")
public class RpaController {

    private final RecordingService recordingService;
    private final PlaybackService playbackService;
    private final TemplateService templateService;

    public RpaController(RecordingService recordingService, PlaybackService playbackService, TemplateService templateService) { … }

    private String getUsername(Principal principal) { … }

    @PostMapping("/record/start")
    public ResponseEntity<String> startRecording() { … }

    @PostMapping("/record/stop")
    public ResponseEntity<List<StepDto>> stopRecording() { … }

    @GetMapping("/record/single-click")
    public ResponseEntity<RecordingService.ClickTarget> captureSingleClick() throws ExecutionException, InterruptedException { … }

    @PostMapping("/templates")
    public ResponseEntity<TemplateDto> saveTemplate(@RequestBody TemplateDto templateDto, Principal principal) { … }

    @GetMapping("/templates")
    public ResponseEntity<List<TemplateDto>> getTemplates(Principal principal) { … }

    @GetMapping("/templates/all")
    public ResponseEntity<List<TemplateDto>> getAllSystemTemplates() { … }

    @DeleteMapping("/templates/{id}")
    public ResponseEntity<String> deleteTemplate(@PathVariable Long id, Principal principal) { … }

    @GetMapping("/agent")
    public ResponseEntity<Map<String, Object>> getAgentInfo() { … }

    @GetMapping("/whoami")
    public ResponseEntity<Map<String, String>> whoAmI(HttpServletRequest request) { … }

    @PostMapping("/play/{templateName}")
    public ResponseEntity<PlayTriggerResponseDto> playTemplate(@PathVariable String templateName,
                                                               @RequestParam(defaultValue = "false") boolean exactTiming,
                                                               @RequestParam(defaultValue = "false") boolean learn,
                                                               Principal principal) { … }

    @PostMapping("/play/batch/{templateName}")
    public ResponseEntity<String> playBatchTemplate(@PathVariable String templateName, @RequestBody List<String> filePaths, Principal principal) { … }

    @GetMapping("/play/status")
    public ResponseEntity<PlaybackStatusDto> getPlaybackStatus() { … }

    @DeleteMapping("/play/queue/{jobId}")
    public ResponseEntity<String> cancelQueuedJob(@PathVariable String jobId) { … }

    @PostMapping("/play/pause")
    public ResponseEntity<String> pausePlayback() { … }

    @PostMapping("/play/resume")
    public ResponseEntity<String> resumePlayback() { … }

    @PostMapping("/play/stop")
    public ResponseEntity<String> stopPlayback() { … }

    @PostMapping("/templates/{id}/dispatch/{targetUsername}")
    public ResponseEntity<String> dispatchTemplate(@PathVariable Long id, @PathVariable String targetUsername) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/entity/StepEntity.java
```java
@Entity
@Table(name = "steps")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StepEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Integer orderIndex;

    @Column(nullable = false)
    private String type;

    private Integer xCoordinate;
    private Integer yCoordinate;

    @Column(nullable = false)
    private Double delay;

    private String actionName;

    @Column(length = 10000)
    private String parameter;

    @Column(columnDefinition = "text")
    private String image;

    public StepEntity copy() {
        return new StepEntity(null, orderIndex, type, xCoordinate, yCoordinate, delay, actionName, parameter, image);
    }
}
```

### RPA/src/main/java/com/nexus/RPA/entity/TemplateEntity.java
```java
@Entity
@Table(name = "templates")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TemplateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private UserEntity user;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "template_id")
    @OrderBy("orderIndex ASC")
    private List<StepEntity> steps = new ArrayList<>();
}
```

### RPA/src/main/java/com/nexus/RPA/entity/UserEntity.java
```java
@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false)
    private String role;
}
```

### RPA/src/main/java/com/nexus/RPA/security/CustomUserDetailsService.java · signatures only
```java
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) { … }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/ExcelPartsCopier.java · signatures only
```java
@Component
public class ExcelPartsCopier {

    static final int EXCEL_MAX_ROWS = 1_048_576;
    private static final int ATTEMPTS = 2;

    private final RobotActionExecutor robot;
    private final RpaContextManager context;

    public ExcelPartsCopier(RobotActionExecutor robot, RpaContextManager context) { … }

    public int copy(String destination, int rowsPerPart, boolean stopOnHashes, BooleanSupplier keepGoing, IntConsumer progress) throws IOException { … }

    private int copyTo(Path file, int rowsPerPart, boolean stopOnHashes, BooleanSupplier keepGoing, IntConsumer progress) throws IOException { … }

    private List<List<String>> readPart(int from, int to, List<String> expectedFirst, BooleanSupplier keepGoing) { … }

    private static int filled(List<String> row) { … }

    static String toCsv(List<String> row) { … }

    static List<List<String>> parse(String text) { … }

    private static int closingQuote(String t, int from) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/ImageMatcher.java · signatures only
```java
final class ImageMatcher {

    static final double MIN_SCORE = 0.85;
    static final double MIN_CONTRAST = 6;

    private static final int SCALE = 4;
    private static final double COARSE_MIN = 0.5;
    private static final int MAX_CANDIDATES = 60;
    private static final int NEAR = 8;
    private static final int TILE_W = 32, TILE_H = 16;
    private static final double MIN_TILE_SCORE = 0.6;

    record Match(int x, int y, double score) {}

    static final class Grey {
        final int w, h;
        final float[] px;

        Grey(int w, int h) { … }

        static Grey of(BufferedImage img) { … }

        Grey cut(int x, int y, int width, int height) { … }

        Grey shrink(int ox, int oy) { … }
    }

    private static final class Pattern {
        final int w, h;
        final float[] centred;
        final double mean, norm;

        Pattern(Grey g) { … }

        double contrast() { … }

        double scoreAt(Grey s, int x, int y) { … }
    }

    static double contrast(Grey picture) { … }

    static Match findNear(Grey screen, Grey picture, int x, int y) { … }

    static Match find(Grey screen, Grey picture, int x, int y) { … }

    private static Match best(Grey screen, Pattern p, int x, int y, int radius) { … }

    static double worstTile(Grey screen, Grey picture, int x, int y) { … }

    private static boolean isSame(Grey screen, Grey picture, Match m) { … }

    private ImageMatcher() { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/RecordingService.java · signatures only
```java
@Service
public class RecordingService implements NativeMouseInputListener, NativeKeyListener {

    private boolean isRecording = false;
    private long lastActionTime = 0;
    private final List<StepDto> currentRecording = new ArrayList<>();
    private int stepCounter = 0;

    private StringBuilder textBuffer = new StringBuilder();
    private boolean ctrlPressed = false;
    private boolean winPressed = false;
    private boolean altPressed = false;
    private boolean shiftPressed = false;

    private boolean isSingleClickCapture = false;
    private CompletableFuture<ClickTarget> singleClickFuture;

    private final ScreenEye eye;
    private String pressedImage;

    public record ClickTarget(int x, int y, String image) {}

    public RecordingService(ScreenEye eye) { … }

    @PostConstruct
    public void init() { … }

    @PreDestroy
    public void cleanup() { … }

    public CompletableFuture<ClickTarget> captureSingleClick() { … }

    public void startRecording() { … }

    public List<StepDto> stopRecording() { … }

    private void flushTextBuffer() { … }

    @Override
    public void nativeMousePressed(NativeMouseEvent e) { … }

    @Override
    public void nativeMouseClicked(NativeMouseEvent e) { … }

    private boolean turnLastClickIntoDoubleClick(int x, int y) { … }

    private String actionForKey(int key) { … }

    @Override
    public void nativeKeyPressed(NativeKeyEvent e) { … }

    @Override
    public void nativeKeyReleased(NativeKeyEvent e) { … }

    @Override
    public void nativeKeyTyped(NativeKeyEvent e) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/RpaContextManager.java · signatures only
```java
@Component
public class RpaContextManager {

    private String currentLoopFile = "";
    private String lastSavedFilePath = "";

    private String motherFolderPath = "C:\\Nexus_Data";
    private String motherFileName = "Data_Output.csv";

    public String getCurrentLoopFile() { … }

    public void setCurrentLoopFile(String currentLoopFile) { … }

    public String getLastSavedFilePath() { … }

    public void setLastSavedFilePath(String lastSavedFilePath) { … }

    public String getMotherFolderPath() { … }

    public void setMotherFolderPath(String motherFolderPath) { … }

    public String getMotherFileName() { … }

    public void setMotherFileName(String motherFileName) { … }

    public String getFullMotherFilePath() { … }

    public void ensureClipboardCleared() { … }

    public boolean clearClipboard() { … }

    private String readClipboard() { … }

    public boolean awaitClipboard(Predicate<String> accepted, int seconds, BooleanSupplier keepGoing) { … }

    public String safeGetClipboardData() { … }

    public boolean saveClipboardToFile(String folderPath, String customFileName) { … }

    public void detectLatestFileInDirectory(String folderPath) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/ScreenEye.java · signatures only
```java
@Component
public class ScreenEye {

    static final int WIDTH = 160, HEIGHT = 64;
    private static final int KEPT_FAILURES = 10;

    private Robot robot;

    public ScreenEye() { … }

    private static Rectangle allScreens() { … }

    public String remember(int x, int y) { … }

    public String rememberUnderMouse(int x, int y) { … }

    public boolean looksLike(String image, int x, int y) { … }

    public Point waitFor(String image, int x, int y, double seconds, BooleanSupplier keepGoing) { … }

    public String saveFailure() { … }

    private record Picture(int dx, int dy, Grey pixels) {
        static Picture parse(String stored) { … }
    }
}
```

### RPA/src/main/java/com/nexus/RPA/service/TemplateService.java · signatures only
```java
@Service
public class TemplateService {

    private final TemplateRepository templateRepository;
    private final UserRepository userRepository;
    private final StepRepository stepRepository;

    public TemplateService(TemplateRepository templateRepository, UserRepository userRepository, StepRepository stepRepository) { … }

    @Transactional
    public TemplateDto saveTemplate(TemplateDto dto, String username) { … }

    @Transactional
    public List<TemplateDto> getAllTemplatesByUser(String username) { … }

    public List<TemplateDto> getAllSystemTemplatesForAdmin() { … }

    public TemplateDto getTemplateByNameAndUser(String name, String username) { … }

    @Transactional
    public int saveImages(Map<Long, String> imagesByStepId) { … }

    private TemplateDto convertToDto(TemplateEntity entity) { … }

    @Transactional
    public void deleteTemplate(Long id, String username) { … }

    @Transactional
    public void dispatchTemplate(Long templateId, String targetUsername) { … }
}
```

### RPA/src/main/java/com/nexus/RPA/service/WindowsKeyTyper.java · signatures only
```java
@Component
public class WindowsKeyTyper {

    interface User32 extends StdCallLibrary {
        short VkKeyScanExW(char ch, Pointer layout);
        int MapVirtualKeyExW(int code, int mapType, Pointer layout);
        Pointer GetKeyboardLayout(int threadId);
        Pointer GetForegroundWindow();
        int GetWindowThreadProcessId(Pointer window, Pointer processId);
        short GetKeyState(int virtualKey);
        void keybd_event(byte virtualKey, byte scanCode, int flags, Pointer extraInfo);
    }

    record KeyEvent(int virtualKey, boolean down) {}

    static final int VK_TAB = 0x09, VK_RETURN = 0x0D, VK_SHIFT = 0x10, VK_CONTROL = 0x11, VK_MENU = 0x12;
    static final int VK_CAPITAL = 0x14, VK_NUMPAD0 = 0x60, VK_RMENU = 0xA5;
    private static final int FLAG_EXTENDED = 1, FLAG_UP = 2;
    private static final long KEY_PAUSE_MS = 12;
    private static final Charset ANSI = Charset.forName("windows-1252");
    private static final String DEAD_KEYS = "^`~¨´";

    public boolean isSupported() { … }

    static List<KeyEvent> plan(char c, short scan) { … }

    private static List<KeyEvent> press(int key) { … }

    private static List<KeyEvent> altCode(char c) { … }

    public void type(String text, BooleanSupplier keepGoing) { … }

    private void sendAll(User32 user32, Pointer layout, List<KeyEvent> events) { … }
}
```

### nexus-rpa-ui/README.md
````md
This is a [Next.js](https://nextjs.org) project bootstrapped with [`create-next-app`](https://nextjs.org/docs/app/api-reference/cli/create-next-app).

## Getting Started

First, run the development server:

```bash
npm run dev
# or
yarn dev
# or
pnpm dev
# or
bun dev
```

Open [http://localhost:3000](http://localhost:3000) with your browser to see the result.

You can start editing the page by modifying `app/page.tsx`. The page auto-updates as you edit the file.

This project uses [`next/font`](https://nextjs.org/docs/app/building-your-application/optimizing/fonts) to automatically optimize and load [Geist](https://vercel.com/font), a new font family for Vercel.

## Learn More

To learn more about Next.js, take a look at the following resources:

- [Next.js Documentation](https://nextjs.org/docs) - learn about Next.js features and API.
- [Learn Next.js](https://nextjs.org/learn) - an interactive Next.js tutorial.

You can check out [the Next.js GitHub repository](https://github.com/vercel/next.js) - your feedback and contributions are welcome!

## Deploy on Vercel

The easiest way to deploy your Next.js app is to use the [Vercel Platform](https://vercel.com/new?utm_medium=default-template&filter=next.js&utm_source=create-next-app&utm_campaign=create-next-app-readme) from the creators of Next.js.

Check out our [Next.js deployment documentation](https://nextjs.org/docs/app/building-your-application/deploying) for more details.
````

### nexus-rpa-ui/src/api/proxy/[...path]/route.ts · signatures only
```ts
import { NextRequest, NextResponse } from 'next/server';

async function handleRequest(req: NextRequest, { params }: { params: { path: string[] } }) { … }

export const GET = handleRequest;
export const POST = handleRequest;
export const PUT = handleRequest;
export const DELETE = handleRequest;
```

### nexus-rpa-ui/src/app/layout.tsx · signatures only
```tsx
import type { Metadata } from "next";
import "./globals.css";
import "./nexus-luxe.css";

export const metadata: Metadata = {
  title: "Nexus RPA Studio",
  description: "Enterprise Automation Platform by Zouhir",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) { … }
```

### nexus-rpa-ui/src/app/page.tsx · signatures only
```tsx
"use client";

import { useState, useEffect, useCallback, useMemo, memo } from "react";
import { motion, AnimatePresence } from "framer-motion";
import { rpaApi } from "../services/api";
import { Template, Step } from "../types";
import {
  Minus, X, Maximize2, Play, Pause, Square, Cpu, GripHorizontal,
  Target, Layers, PlayCircle, Combine, CheckSquare, Square as SquareIcon,
  Globe, ArrowRight, Code2, Search, Activity, Zap
} from "lucide-react";
import Button from "../components/ui/Button";
import InteractiveBackground from "../components/animations/InteractiveBackground";
import TemplateCard from "../components/features/TemplateCard";
import RecordingOverlay from "../components/features/RecordingOverlay";
import PlaybackOverlay from "../components/features/PlaybackOverlay";
import TimingToggle from "../components/ui/TimingToggle";
import StepEditor from "../components/features/StepEditor";
import HeroSection from "../components/features/HeroSection";
import EditorHeader from "../components/features/EditorHeader";
import BatchModal from "../components/features/BatchModal";
import { usePlaybackStatus } from "../hooks/usePlaybackStatus";
import { useStepList } from "../hooks/useStepList";

const formatSeconds = (sec: number) => { … };

const MemoBackground = memo(InteractiveBackground);

export default function Dashboard() { … }
```

### nexus-rpa-ui/src/services/api.ts · signatures only
```ts
import axios from 'axios';
import { Template, Step, PlaybackStatus } from '../types';
import { isExactTiming } from './runSettings';

const API_BASE_URL = 'http://localhost:9833/api/v1/rpa';

export const rpaApi = {
  startRecording: async (): Promise<string> => { … },
  stopRecording: async (): Promise<Step[]> => { … },
  captureSingleClick: async (): Promise<{ … }> => { … },
  saveTemplate: async (template: Template): Promise<Template> => { … },
  getTemplates: async (): Promise<Template[]> => { … },
  deleteTemplate: async (templateId: number): Promise<void> => { … },
  playTemplate: async (templateName: string): Promise<string> => { … },
  playBatchTemplate: async (templateName: string, filePaths: string[]): Promise<string> => { … },
  getPlaybackStatus: async (): Promise<PlaybackStatus> => { … },
  pausePlayback: async (): Promise<void> => { … },
  resumePlayback: async (): Promise<void> => { … },
  stopPlayback: async (): Promise<void> => { … }
};
```

### nexus-rpa-ui/src/services/indicators.ts · signatures only
```ts
import { Step } from "../types";
import { reindex } from "../hooks/useStepList";

export interface Indicator {
  start: number;
  end: number;
  linkIndex: number | null;
  motherIndex: number;
  clickIndexes: number[];
  macros: string[];
}

const isAction = (s: Step, name: string) => s.type === "ACTION" && s.actionName === name;
const isMacro = (s?: Step) => !!s && s.type === "ACTION" && !!s.actionName?.startsWith("CUSTOM_PROC_");

export function findIndicators(steps: Step[]): Indicator[] { … }

function changeBlocks(steps: Step[], change: (blocks: Step[][]) => Step[][]): Step[] { … }

export const readMother = (step: Step): { folder: string; filename: string } => { … };

export const duplicateIndicator = (steps: Step[], n: number): Step[] =>
  changeBlocks(steps, (blocks) => { … });

export const removeIndicator = (steps: Step[], n: number): Step[] =>
  changeBlocks(steps, (blocks) => blocks.filter((_, i) => i !== n));

export const moveIndicator = (steps: Step[], n: number, to: number): Step[] =>
  changeBlocks(steps, (blocks) => { … });
```

### nexus-rpa-ui/src/services/runSettings.ts
```ts
const KEY = "nexus_exact_timing";

export const isExactTiming = (): boolean =>
  typeof window !== "undefined" && localStorage.getItem(KEY) === "1";

export const setExactTiming = (exact: boolean) => localStorage.setItem(KEY, exact ? "1" : "0");
```

### nexus-rpa-ui/src/services/webApi.ts · signatures only
```ts
import axios from "axios";
import { Template, PlaybackStatus, PlayTriggerResponse } from "../types";
import { isExactTiming } from "./runSettings";

const getServerApiUrl = (): string => { … };

const DEFAULT_ROBOT_URL = "http://10.10.10.50:9833";

export const getRobotBaseUrl = (): string => { … };

export const hasChosenRobot = (): boolean => { … };

const canRunRobot = async (url: string): Promise<boolean> => { … };

export const findRobotOnThisPc = async (): Promise<string | null> => { … };

export const setRobotBaseUrl = (url: string) => { … };

const getHeaders = () => { … };

let lastStatusJson = "";
let lastStatus: PlaybackStatus | null = null;

export const webApi = {
  login: async (credentials: { username: string; password: string }) => { … },

  register: async (userData: { username: string; password: string }) => { … },

  getUsers: async (): Promise<string[]> => { … },

  deleteUser: async (username: string): Promise<void> => { … },

  getTemplates: async (): Promise<Template[]> => { … },

  getAllSystemTemplates: async (): Promise<Template[]> => { … },

  saveTemplate: async (template: Template): Promise<Template> => { … },

  deleteTemplate: async (id: number): Promise<void> => { … },

  dispatchTemplate: async (templateId: number, targetUsername: string): Promise<string> => { … },

  playTemplate: async (name: string, learn = false): Promise<PlayTriggerResponse> => { … },

  captureClick: async (signal: AbortSignal): Promise<{ … }> => { … },

  cancelQueuedJob: async (jobId: string): Promise<void> => { … },

  getPlaybackStatus: async (): Promise<PlaybackStatus> => { … },

  pausePlayback: async (): Promise<void> => { … },

  resumePlayback: async (): Promise<void> => { … },

  stopPlayback: async (): Promise<void> => { … },
};
```

### nexus-rpa-ui/src/types/index.ts
```ts
export interface Step {
  orderIndex: number;
  type: "CLICK" | "ACTION" | "MACRO";
  xCoordinate?: number;
  yCoordinate?: number;
  delay: number;
  actionName?: string;
  parameter?: string;
  image?: string;
}

export interface AuthResponse {
  token: string;
  username: string;
}

export interface Template {
  id?: number;
  name: string;
  ownerUsername?: string;
  steps: Step[];
}

export interface QueueItem {
  jobId: string;
  templateName: string;
  requestedBy: string;
  estimatedDurationSeconds: number;
  estimatedWaitSecondsBeforeStart: number;
  position: number;
}

export interface PlayTriggerResponse {
  status: "STARTED" | "QUEUED";
  message: string;
  queuePosition: number;
  estimatedWaitSeconds: number;
}

export interface PlaybackStatus {
  playing: boolean;
  paused: boolean;
  templateName: string;
  triggeredByUser?: string;
  currentStep: number;
  totalSteps: number;
  stepDescription: string;
  remainingSeconds: number;
  totalQueueWaitSeconds?: number;
  progressPercent: number;
  queueSize?: number;
  lastError?: string;
  lastNotice?: string;
  queue?: QueueItem[];
}
```

### nexus-rpa-ui/src-tauri/src/main.rs
```rust
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    app_lib::run();
}
```
## Not included
- omitted (budget): 78 files — see `[omitted]` in Structure
