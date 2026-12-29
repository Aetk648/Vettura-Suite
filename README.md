# Vettura Suite · 联合工坊

这是联合工坊 1.0.0 中四组功能的源码摘录，面向 Minecraft 1.21.1、NeoForge 21.1.268 和 Java 21。现有实现依赖 Vettura 的载具接口以及适配车型的布局。仓库只提供源代码和文本配置。

## 代码导览

| 功能 | 模块与入口 | 重点 |
| --- | --- | --- |
| 房车生活 | [松野](modules/pinecamp_living/src/pinecamp)、[荒野行营](modules/pinecamp_outrider/src/outrider)、[霜脊](modules/borealis_living/src/borealis)、[风沙营地](modules/badlands_camp/src/badlands) | 床铺占用、夜间入睡、抽屉存取、帐篷展开空间及布帘 |
| 随车厨房 | [Galley](modules/pinecamp_galley/src/galley) | 烤架和森罗物语厨房的五种厨具、加热进度、行车暂停 |
| 拖挂与绞盘 | [Hitch](modules/pinecamp_hitch/src/sandline)、[Winch](modules/pinecamp_winch/src/winch)、[EggLink](modules/wayfarer_egg_link/src/wayfarer) | 牵引连接、半挂鞍座、绞盘收绳、WW139 拖挂修正 |
| 共用车型适配 | [冰原双雄](modules/icefield_works/src/iceworks)、[西风车行](modules/westwind_road/src/westwind/road) | 履带货舱、柜体、灶台、照明和挂点 |
| 车身旧化 | [Roadwear](modules/pinecamp_roadwear/src/roadwear) | 服务器采样、车轮泥雪、冲洗、车漆与存档同步 |

## 集成说明

1. 保持联合包单入口。各模块的 `src` 是 Java 源目录，`resources` 是资源根目录。[VetturaSuite.java](src/suite/VetturaSuite.java) 给出这 11 个模块的初始化顺序。并入完整工程时只移植相应实现，保留其他模块及现有入口。
2. 使用 JDK 21、NeoForge 1.21.1 开发类路径、Vettura 1.3.0-alpha.3、Vextris 0.1.4.5、森罗物语厨房 1.7.0 及其前置。随车厨房直接复用荒野行营的车厢交互。加载 [四个 Mixin 配置](integration/mixins.toml) 各一次，保留 `hitch/postline.json`、语言文件和旧存档使用的命名空间。
3. 完整运行需要与车型匹配的布局、网格和贴图。可用 [资源指纹清单](runtime-assets.sha256) 核对本地 49 个独立资源。尤其是 Z07 的 `layout.bin` 参与交互定位。缺少资源时不能直接运行。此处未包含游戏 JAR、外部依赖、模型、贴图、车辆包、存档或本机配置。
4. 为便于独立审阅，摘录中的旧化功能只保留地面载具和拖挂车辆，移除了对北辰直升机的直接引用和两项专用 Mixin。西风车行的储物交互和车库提示限定在相关车型。牵引绞盘和物流吊机属于不同系统，此处只含前者。
5. 已使用 JDK 21 对选定源码单独编译，并核对 17 个 Mixin 的类路径。完整联合包的游戏测试结果不代表此摘录可独立启动。

## Integration notes

This is a source review branch for a community add-on. It contains 11 modules covering RV living, onboard cooking, towing and winch recovery, and ground-vehicle weathering. Preserve the shared entry point, resource namespaces, packet identifiers and save keys when integrating changes. The initialization list here covers only the selected modules.

Each module contributes a Java source root and, where applicable, a resource root. Use the NeoForge development classpath with Vettura, Vextris and Kaleidoscope Cookery. Four Mixin configurations are listed in [integration/mixins.toml](integration/mixins.toml). The asset list records checksums only. Runtime meshes, layout data and textures must be supplied separately. This branch has been compile-checked and does not distribute a standalone mod.

[Vettura documentation](https://vettura.staticgrove.net/en/) · [Vettura API](https://vettura.staticgrove.net/en/alpha/api)
