# libs/miuix-glass-0.9.5-rc02-fix.aar

官方 `top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc02` 的二进制，**只换掉一个类**：`GlassShaderKt` 里的两段 AGSL 着色器字符串改成上游修复版。其余字节一一对应，没有重新编译、没有改 API。

## 为什么

真机崩溃栈（小米 17 Pro Max / 澎湃OS，Lazy 列表里的玻璃卡）：

```
java.lang.IllegalArgumentException: error: 194: construction of array type 'float2[25]' is not supported
const float2 kVogel[25] = float2[25](...)
error: 194: initializers are not permitted on arrays
error: 232/233/234: unknown identifier 'kVogel' / 'tap'
  at android.graphics.RuntimeShader.nativeCreateBuilder
  → RuntimeShader_androidKt.RuntimeShader
  → BackdropEffectScopeKt.runtimeShaderEffect
  → GlassUniformsKt.glassEffect
  → GlassPipeline.configureEffects
  → DrawBackdropNode.draw
```

- `ff58eff4`（11-27）为了整洁，把 25 个 Vogel 采样点写成了 `const float2 kVogel[25] = float2[25](...)`。SkSL 严格实现不接受「数组构造 + 初始化列表」，这台机器直接拒编。
- 异常发生在 `RuntimeShader` **构造**时、由 draw 阶段触发，`try/catch` 包不住渲染线程，所以只能在二进制层面让着色器能编过。
- `ec9c4773`（11-28，`library: Recreate graphics resources after resume on Xiaomi MediaTek devices`）把数组换成 25 行逐点展开，正好就是这台机器的场景。
- 上游虽然修了，但 Maven Central 上最新仍是 rc02（`maven-metadata.xml` 实测），所以本地替换。

## 怎么做的

1. `GlassShader.kt` / `MaterialAgsl.kt` 取 `ec9c4773` 版本，解析 `${MaterialAgsl.SilhouetteSdf}`、`${RimLighting}`、`$FIT_*` 等等值后得到两段完整着色器（`GLASS_SHADER` 17,562 字符，`GLASS_COLOR_BLEND_SHADER` 2,805 字符）。
2. 生成一个同签名 Java 类 `top.yukonga.miuix.kmp.glass.internal.GlassShaderKt`（`getGLASS_SHADER()` / `getGLASS_COLOR_BLEND_SHADER()` + 两个 KEY 常量），`javac --release 11`。
3. 把该 .class 替换进 AAR 的 `classes.jar`，重新打包。
4. `app/build.gradle.kts` 里去掉 `top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc02`，改用 `implementation(files("libs/miuix-glass-0.9.5-rc02-fix.aar"))`；它的依赖（`miuix-blur` / `miuix-material` / `miuix-ui`）本来就在依赖表里，版本一致。

校验：两版 shader 的 uniform 声明逐条相同（`in_pad` / `in_maxCoord` / `in_alphaEdge` / `in_iorRefl` / `in_tint` / `in_whiteMixBg` / `in_darker` / `in_lightDir` / `in_lightAmt` / `in_lumCurve` / `in_satBri` / `in_edgePow` / `in_blend0..2` / `in_blendMode` / `shader child`），所以 rc02 的 `GlassUniformsKt` 不需要动。

## 什么时候删

Miuix 发布 0.9.5 正式版（Maven 上能拉到不含 `float2[25]` 的 glass）之后：
删掉 `libs/` 这一份，依赖改回 `implementation("top.yukonga.miuix.kmp:miuix-glass:<新版本>")`，再核对一次 `GlassDefaults` / `GlassShape` 签名。
