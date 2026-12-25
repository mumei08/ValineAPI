# ValineAPI

Minecraft Java Edition **1.20.1**、Java **17** 向けのライブラリ・輸送 MOD です。MOD ID は `valineapi` です。開発環境は Minecraft Forge **47.4.20** と ForgeGradle **6.0.54**、連携先は Mekanism 10.4.16 です。

| 対象 | 保存クラス | Capability | 換算 |
| --- | --- | --- | --- |
| エネルギー | `BigEnergyStorage` | `ValineCapabilities.ENERGY` | 1 VE = `Long.MAX_VALUE` FE |
| 液体 | `BigFluidTank` | `ValineCapabilities.FLUID` | 1 VF = `Long.MAX_VALUE` mB（液体） |
| ガス・Mekanism の化学物質 | `BigGasTank` | `ValineCapabilities.GAS` | 1 VG = `Long.MAX_VALUE` mB |

`Long.MAX_VALUE` は **9,223,372,036,854,775,807** です。API の `BigInteger` は VE・VF・VG の整数部を表します。1 VE・VF・VG 未満の端数は外部単位の整数で保持し、`ValineAmount` を受け取る `insertExact`・`extractExact` で扱えます。旧 BigMatter 1.x で保存したバッファと標準ストレージは、保存時の FE・mB と等価になるよう読み込み時に換算します。

## ビルドと導入

JDK 17 で次を実行します。初回は Gradle と Minecraft 開発用の依存関係がダウンロードされます。

```powershell
.\gradlew.bat --no-daemon build
```

`build/libs/valineapi-1.20.1-4.6.0.jar` をクライアントとサーバーの `mods` に入れます。旧版を導入済みなら、その JAR と入れ替えてください。Mekanism の設備や設定装置を使う場合は、両方に Mekanism 10.4.16 も入れてください。

旧版のワールドを読み込むと、保存済みのパイプ・蓄電池・タンクとそのアイテムを `bigmatter:` から `valineapi:` に移行します。配置済みの貯蔵設備の中身やパイプの面設定も引き継ぎます。他の MOD の依存宣言やデータパック・コマンドで旧 ID を参照している箇所は、新しい ID に更新してください。

## 蓄電池・タンク

| 貯蔵ブロック | クラフト画面の中央に置くもの |
| --- | --- |
| VE 蓄電池 | VE ケーブル |
| VF 液体タンク | VF 液体パイプ |
| VG ガスタンク | VG ガスパイプ |

作業台の中央に対応する部品、上段中央に**ダイヤモンド1個**、残り7マスに鉄インゴットを置くと1個作れます。対応するパイプやケーブルを入手するとレシピブックに表示されます。クリエイティブではレッドストーンタブから入手できます。

**同じ接続網に対応する Valine の蓄電池・タンクがあると、VE・VF・VG は必ずその種類の貯蔵設備を経由します。** 例えば発電機・VE 蓄電池・機械を同じケーブルにつなぐと、先に蓄電池に充電し、そこから機械に給電します。タンクに別の液体が入っている場合など、貯蔵できない資源は搬出元かパイプのバッファで待機します。判定は読み込み済みの範囲で資源ごとに行います。対応する貯蔵設備がない系統は直接搬送できます。

蓄電池・タンクに接するパイプ面は、通常は `NORMAL` のままで自動的に入出力します。`PUSH` は貯蔵設備への搬入専用、`PULL` は貯蔵設備からの搬出専用です。貯蔵設備同士で移し替える場合は搬出元を `PULL` にしてください。`NONE` で切断した設備は経由しません。

空の手で右クリックすると、現在の残量、資源 ID、端数、ゲージを表示する貯蔵画面が開きます。ゲージには、その量に合わせた目盛上端を表示します。桁数が多い残量は2の累乗の範囲で表示します。液体タンクの「タンクへ」「容器へ」ボタンは、枠で示されたホットバースロットのバケツなどを使います。バケツでタンクを直接右クリックして出し入れすることもできます。

液体・化学物質は一つのタンクに一種類ずつ入ります。通常の採掘では内容を保持したままアイテム化でき、再設置すると内容を復元します。

貯蔵ブロックには固定の容量上限を設定していません。使用メモリは数量の桁数に応じて増えます。実用上の上限はワールドを動かす JVM の空きヒープ、Java の `BigInteger` の実装範囲、ワールドの保存形式で決まります。

## パイプの設置と設定

クラフトでは中央にバケツ（液体）・ガラス（ガス）・レッドストーン（エネルギー）・チェスト（アイテム）のいずれかを置き、上下に鉄インゴット、左右に銅インゴットを置きます。1回で8個作れ、ダイヤモンドは貯蔵設備のクラフトに使います。各レシピは中央の材料の入手でレシピブックに表示されます。

**Valine 統合パイプ**（`valineapi:universal_pipe`）は VE ケーブル・VF 液体パイプ・VG ガスパイプ・アイテムパイプを各1本、順不同でクラフトすると1本作れます。4種類を同じ tick に搬送し、種類ごとにバッファを独立して保存します。面の設定は4種類で共通です。統合パイプ同士のほか、専用パイプにも接続でき、専用パイプの区間には対応する種類だけが流れます。

同種のパイプまたは統合パイプを設備間につなぎます。パイプ自身に搬出元から吸い出させるには、Mekanism の設定装置（Configurator）を持ち、搬出元に面したパイプ面を初期設定から**スニーク右クリックで 2 回**切り替え、**吸い出し（PULL）**にします。搬入先に面した面は通常または押し出しに設定します。右クリックで現在の設定を表示します。

接合アームをクリックしたときは、そのアームが伸びる方向を選びます。例えば東向きのアームを上からクリックすると東側の設定を操作します。中央の本体をクリックしたときは、クリックした面を選びます。

| パイプ面の設定 | 動作 |
| --- | --- |
| 通常（NORMAL） | 設備が押し込んだ資源を受け付け、接続先にも送り出します。Valine の蓄電池・タンクから機械への自動供給も行います。パイプ同士は共通の搬送対象があり、向かい合う両面が通常なら接続します。 |
| 押し出し（PUSH） | 設備に送り出します。設備が自分で引き出す場合も貯蔵設備の経由条件を守ります。アイテムは接続網のバッファを優先し、次に `PULL` 面の搬出元から取り出します。 |
| 吸い出し（PULL） | パイプ自身が隣の設備から引き出し、接続網の搬入先に送ります。 |
| 切断（NONE） | その面の接続を切ります。 |

ValineAPI の Capability を使う設備間では、パイプに独自の速度制限を設けず、`BigInteger` の整数部と端数を1 tickで転送します。Mekanism のエネルギー設備にはネイティブ Joule の Capability で接続し、1回の呼び出しで最大 `FloatingLong.MAX_VALUE`（18,446,744,073,709,551,615.9999 J）を要求します。VE との換算は Mekanism の `feConversionRate` に従い、1 FE 未満も有理数として保持します。

Forge 液体と FE の一回の呼び出しは最大 `Integer.MAX_VALUE` mB または FE、Mekanism の化学物質の一回の呼び出しは最大 `Long.MAX_VALUE` mB（1 VG）です。実際の量には設備側の入出力設定・受け入れ容量・レート制限が適用されます。

搬出元と搬入先は読み込み済みチャンク内で探索します。VE・VF・VG では、搬入先が事前確認より少ない量を受け入れた場合に残りをバッファに保持して再送します。全パイプのバッファと面設定は設置中だけワールドに保存します。パイプを壊すと残っていたアイテムは別にドロップし、VE・VF・VG の残量は失われます。再設置時は空で全ての面が通常に戻ります。旧版のパイプアイテムに保存されたデータも、読み込み時に取り除きます。

### アイテムパイプ

チェストや、接続面に Forge の `IItemHandler` を公開する機械へアイテムを運びます。搬出元側を `PULL`、搬入先側を `NORMAL` または `PUSH` に設定します。Mekanism の機械から取り出すときは、機械側でも接続面をアイテムの出力に設定します。機械の自動搬出は `NORMAL` 面と `PULL` 面のどちらでも受け付けます。

アイテムパイプと統合パイプは、メインハンドを空にしてスニーク右クリックすると面の設定を切り替えられます。Mekanism の設定装置でも操作できます。搬入先側が `NONE` のときは、その面を `NORMAL` または `PUSH` に戻すと搬送できます。

`PULL` に Valine 側の tick あたりの速度制限はありません。搬入先の空きを事前に確認し、空きがなければ搬出元に残します。吸い出した後に受け入れを拒否された分は、そのパイプにアイテムの NBT ごと保存して毎 tick 再送します。搬出専用の面に返送する必要はありません。搬送待ちの間、そのパイプでは新たな吸い出しを休止します。

機械の自動搬出は、その場で渡せる分を直接渡し、残りを入口の空きバッファに最大1スタック保管します。受け取れない分は搬出元に残ります。4.4 系のパイプに残ったアイテムも再送の対象です。

### Jade

Jade 11.13.2 との連携を確認しています。パイプに照準を合わせると選択した接合部の面と設定、搬送待ちの資源の種類とアイテム数を、蓄電池やタンクに合わせると残量と端数を表示します。桁数の大きい貯蔵量は 2 の累乗の範囲で表示します。マルチプレイでこの情報を表示するには、クライアントとサーバーの両方に Jade を導入します。

### Mekanism の吹き込みタイプを運ぶ

既存の VG タンクとパイプで、ガス・吹き込みタイプ・顔料・懸濁液を扱えます。レッドストーンや炭素の吹き込みタイプを冶金吹込機や吹込ファクトリーに供給する場合は、VG パイプを機械の「吹き込みタイプ」の入力面につなぎます。VG タンクから取り出すときは、タンク側のパイプ面を `NORMAL` または `PULL`、機械側を `NORMAL` または `PUSH` にします。Mekanism の化学タンクから VG タンクに移す場合は、化学タンクの出力面につないだパイプ面を `PULL` にします。

## 他の MOD の開発環境に追加

別の ForgeGradle プロジェクトから利用する場合は、上記 JAR をそのプロジェクトの `libs` に置きます。[ForgeGradle のローカル MOD 依存関係](https://docs.minecraftforge.net/en/fg-6.x/dependencies/#local-mod-dependencies)

```groovy
repositories {
    flatDir { dirs 'libs' }
}

dependencies {
    implementation fg.deobf('com.kaede.ValineAPI:valineapi-1.20.1:4.6.0')
}
```

利用する MOD の `mods.toml` に以下を追加します。`yourmod` は自分の MOD ID に置き換えてください。

```toml
[[dependencies.yourmod]]
modId="valineapi"
mandatory=true
versionRange="[4.2.0,5.0.0)"
ordering="AFTER"
side="BOTH"
```

## Java API

4.0 から公開 API のパッケージは `com.kaede.ValineAPI.api` です。旧版の Java API を利用している MOD は、Gradle の依存関係と Java の import を更新して再ビルドしてください。

```java
import com.kaede.ValineAPI.api.*;
import java.math.BigInteger;
import net.minecraft.resources.ResourceLocation;

BigInteger amount = BigInteger.ONE.shiftLeft(200);
var water = new FluidKey(new ResourceLocation("minecraft", "water"));
var hydrogen = new ResourceLocation("yourmod", "hydrogen");

var fluid = new BigFluidTank();
var gas = new BigGasTank();
var energy = new BigEnergyStorage();

fluid.insert(water, amount, TransferAction.EXECUTE);
gas.insert(hydrogen, amount, TransferAction.EXECUTE);
energy.insert(amount, TransferAction.EXECUTE);
energy.insertExact(ValineAmount.fromLegacy(500), TransferAction.EXECUTE); // 500 FE 相当を追加

BigInteger preview = fluid.extract(water, amount, TransferAction.SIMULATE);
BigInteger moved = fluid.extract(water, preview, TransferAction.EXECUTE);
ValineAmount energyWithRemainder = energy.storedExact();
```

- `insert` と `extract` は VE・VF・VG の整数単位で、実際に移動した量を返します。端数を含む残量は `storedExact` または `contentsExact` で確認します。例えば 500 FE 相当の蓄電量は整数部が 0 VE、端数が 500 FE です。
- 他の MOD が独自にハンドラーを実装している場合、旧 API の `BigInteger` 引数や戻り値を VE・VF・VG に合わせて更新してください。端数を扱う実装では `Exact` 系のメソッドも実装します。
- `SIMULATE` は現在の状態で移動できる量を返します。`EXECUTE` は呼び出し時点の状態で再計算します。両方とも設備を所有するゲームスレッドで呼び出してください。
- 液体と化学物質は一つのタンクにつき一種類です。液体はレジストリ ID と任意の NBT で区別します。既存の Forge `FluidStack` からは `FluidKey.fromForgeStack(stack)` で識別子を取得できます。
- VG の通常のガスは従来どおり名前空間付き ID を使います。Mekanism の吹き込みタイプ・顔料・懸濁液は `VgChemicalType` でキーを作ります。たとえば `VgChemicalType.INFUSE_TYPE.key(new ResourceLocation("mekanism", "redstone"))` を `BigGasHandler` に渡します。`valineapi:mekanism/` 以下の種類別プレフィックスは化学物質のキーに使います。そのプレフィックスに該当するガス ID は `VgChemicalType.GAS.key(id)` でエンコードします。
- 既定容量は `Optional.empty()` です。容量を指定する場合は `new BigEnergyStorage(Optional.of(capacity), listener)` のように作成します。液体・ガスにも同じ形式のコンストラクターがあります。
- 整数部は `BigInteger`、端数は外部単位の `long` で保持します。実際の上限は JVM のヒープ、`BigInteger` の実装範囲、NBT や通信経路の制限で決まります。[Java 17 BigInteger](https://docs.oracle.com/javase/jp/17/docs/api/java.base/java/math/BigInteger.html)

## VE 対応機械を作る

`VeMachineBlockEntity` を継承し、機械の容量と加工 1 tick あたりの消費電力を指定します。VE、Forge Energy、Mekanism 導入時の Joule Capability と、ワールドへの残量保存は基底クラスが処理します。

```java
import com.kaede.ValineAPI.api.MachineEnergy;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.VeMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class CrusherEntity extends VeMachineBlockEntity {
    public CrusherEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CRUSHER.get(), pos, state,
              MachineEnergy.Settings.consumer(ValineAmount.fromLegacy(10_000), ValineAmount.fromLegacy(80)));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrusherEntity machine) {
        if (!level.isClientSide && machine.canProcess() && machine.energy().consumeForTick()) {
            machine.advanceRecipe();
        }
    }
}
```

`ModBlockEntities.CRUSHER` は自分の MOD に登録した `BlockEntityType` です。ブロックの `getTicker` では `createTickerHelper(type, ModBlockEntities.CRUSHER.get(), CrusherEntity::serverTick)` を返します。`canProcess` と `advanceRecipe` は機械ごとに実装し、材料や出力枠を確認してから `consumeForTick()` を呼びます。例では容量が 10,000 FE 相当、加工コストが 80 FE 相当です。電力が足りない tick は残量を消費せず、`false` を返します。

- `Settings.consumer` は全方向を入力、`Settings.generator` は全方向を出力にします。面ごとに指定するには `energySide(Direction face, MachineEnergy.Side defaultSide)` をオーバーライドし、`INPUT`・`OUTPUT`・`INPUT_OUTPUT`・`DISABLED` を返します。方向指定なしのエネルギー問い合わせは空を返すので、外部からは実際の接続面を指定します。
- 回転や設定変更で面の役割が変わった場合は、状態更新後に `energy().refreshSides()` を呼びます。機械独自の面設定や加工進捗を保存するときは、`load` と `saveAdditional` で基底クラスの処理も呼びます。
- 発電機は `energy().generate(amount, action)` でバッファに充電し、実際に追加した量を受け取ります。燃料を消費する前に `SIMULATE` で空き容量を確認できます。VE ケーブルから取り出す場合は、発電機側のケーブル面を `PULL` に設定します。
- 既存の基底クラスがある場合は `new MachineEnergy(this, settings)` をフィールドに持ちます。Capability の問い合わせを `getCapability` に委譲し、該当しない場合は `super.getCapability` に渡します。`invalidateCaps`・`reviveCaps` も委譲し、`serializeNBT`・`deserializeNBT` の結果を自分の NBT に保存・復元します。[Forge Capability の公開とライフサイクル](https://docs.minecraftforge.net/en/1.20.1/datastorage/capabilities/)
- `BigEnergyHandler.capacityExact()` は 1 VE 未満の容量も返します。独自のストレージには `BigEnergyStorage.withCapacity(ValineAmount, Runnable)` を使えます。容量はワールド内に保存済みの蓄電量以上に設定してください。

## 開発時の検証

`build` はストレージの大容量保存・復元を検証します。専用の GameTest サーバーで連携も確認するには、Minecraft サーバーの使用条件に同意済みの `eula.txt` を `runGameTests` に置き、`./gradlew runGameTestServer -PmekanismTest -PjadeTest` を実行します。各 MOD は対応するオプションで読み込みます。

## ソース構成

`src/main/java/com/kaede/ValineAPI` 以下では、他の MOD から使う Java API を `api`、ゲーム内機能の実装を `internal` に置いています。テストも `src/test/java/com/kaede/ValineAPI` に同じ階層で配置しています。

| パッケージ | 役割 |
| --- | --- |
| `internal.registry` | ブロック・アイテム・ブロックエンティティ・メニューの登録 |
| `internal.pipe` | パイプの接続・転送・レンチ操作 |
| `internal.storage` | 蓄電池・液体タンク・ガスタンクとその保存 |
| `internal.resource` | パイプと貯蔵設備が共有する資源・Capability の処理 |
| `internal.compat` | Forge と Mekanism の搬入・搬出アダプター |
| `internal.menu` | 貯蔵メニュー、操作、残量データの同期 |
| `internal.client` | クライアント側の貯蔵画面 |

## ライセンス

ValineAPI は MIT ライセンスで配布します。ライセンス本文は配布 JAR の `META-INF/LICENSE` にも含まれます。[LICENSE](LICENSE)
