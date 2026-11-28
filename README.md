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

`build/libs/valineapi-1.20.1-4.1.0.jar` をクライアントとサーバーの `mods` に入れます。旧版を導入済みなら、その JAR と入れ替えてください。Mekanism の設備や設定装置を使う場合は、両方に Mekanism 10.4.16 も入れてください。

旧版のワールドを読み込むと、保存済みのパイプ・蓄電池・タンクとそのアイテムを `bigmatter:` から `valineapi:` に移行します。配置済みの貯蔵設備の中身やパイプの面設定も引き継ぎます。他の MOD の依存宣言やデータパック・コマンドで旧 ID を参照している箇所は、新しい ID に更新してください。

## 蓄電池・タンク

| 貯蔵ブロック | クラフト画面の中央に置くもの |
| --- | --- |
| VE 蓄電池 | VE ケーブル |
| VF 液体タンク | VF 液体パイプ |
| VG ガスタンク | VG ガスパイプ |

作業台の中央に対応する部品、上段中央に**ダイヤモンド1個**、残り7マスに鉄インゴットを置くと1個作れます。対応するパイプやケーブルを入手するとレシピブックに表示されます。クリエイティブではレッドストーンタブから入手できます。

充電済みの VE 蓄電池は、初期設定（`NORMAL`）の VE ケーブルで機械の電力入力面につなぐだけで給電できます。蓄電池間で電力を移す場合や、VF・VG タンクから取り出す場合は、搬出元に面したパイプ面を `PULL` にします。

空の手で右クリックすると、現在の残量、資源 ID、端数、ゲージを表示する貯蔵画面が開きます。ゲージには、その量に合わせた目盛上端を表示します。桁数が多い残量は2の累乗の範囲で表示します。液体タンクの「タンクへ」「容器へ」ボタンは、枠で示されたホットバースロットのバケツなどを使います。バケツでタンクを直接右クリックして出し入れすることもできます。

液体・化学物質は一つのタンクに一種類ずつ入ります。通常の採掘では内容を保持したままアイテム化でき、再設置すると内容を復元します。

貯蔵ブロックには固定の容量上限を設定していません。使用メモリは数量の桁数に応じて増えます。実用上の上限はワールドを動かす JVM の空きヒープ、Java の `BigInteger` の実装範囲、ワールドの保存形式で決まります。

## パイプの設置と設定

クラフトでは中央にバケツ（液体）・ガラス（ガス）・レッドストーン（エネルギー）のいずれかを置き、上下に鉄インゴット、左右に銅インゴットを置きます。1回で8個作れ、ダイヤモンドは貯蔵設備のクラフトに使います。各レシピは中央の材料の入手でレシピブックに表示されます。

同種のパイプを設備間につなぎます。パイプ自身に搬出元から吸い出させるには、Mekanism の設定装置（Configurator）を持ち、搬出元に面したパイプ面を初期設定から**スニーク右クリックで 2 回**切り替え、**吸い出し（PULL）**にします。搬入先に面した面は通常または押し出しに設定します。右クリックで現在の設定を表示します。

接合アームをクリックしたときは、そのアームが伸びる方向を選びます。例えば東向きのアームを上からクリックすると東側の設定を操作します。中央の本体をクリックしたときは、クリックした面を選びます。

| パイプ面の設定 | 動作 |
| --- | --- |
| 通常（NORMAL） | 設備が押し込んだ資源を受け付け、接続先にも送り出します。VE ケーブルでは隣の VE 蓄電池から機械への自動給電も行います。同種のパイプ同士は、向かい合う両面が通常なら接続します。 |
| 押し出し（PUSH） | 設備に送り出します。設備からパイプのバッファを引き出すこともできます。 |
| 吸い出し（PULL） | パイプ自身が隣の設備から引き出し、接続網の搬入先に送ります。 |
| 切断（NONE） | その面の接続を切ります。 |

ValineAPI の Capability を使う設備間では、パイプに独自の速度制限を設けず、`BigInteger` の整数部と端数を1 tickで転送します。Mekanism のエネルギー設備にはネイティブ Joule の Capability で接続し、1回の呼び出しで最大 `FloatingLong.MAX_VALUE`（18,446,744,073,709,551,615.9999 J）を要求します。VE との換算は Mekanism の `feConversionRate` に従い、1 FE 未満も有理数として保持します。

Forge 液体と FE の一回の呼び出しは最大 `Integer.MAX_VALUE` mB または FE、Mekanism の化学物質の一回の呼び出しは最大 `Long.MAX_VALUE` mB（1 VG）です。実際の量には設備側の入出力設定・受け入れ容量・レート制限が適用されます。

搬出元と搬入先は読み込み済みチャンク内で探索します。搬入先が事前確認より少ない量を受け入れた場合、残りをパイプのバッファに保持して再送します。設置中はバッファと面設定をワールドに保存します。パイプをアイテム化すると、バッファ内の資源と面設定は失われ、再設置時は空で全ての面が通常に戻ります。旧版のパイプアイテムに保存されたデータも、読み込み時に取り除きます。

### Mekanism の吹き込みタイプを運ぶ

既存の VG タンクとパイプで、ガス・吹き込みタイプ・顔料・懸濁液を扱えます。レッドストーンや炭素の吹き込みタイプを冶金吹込機や吹込ファクトリーに供給する場合は、VG パイプを機械の「吹き込みタイプ」の入力面につなぎます。VG タンクから取り出すときは、タンク側のパイプ面を `PULL`、機械側を `NORMAL` または `PUSH` にします。Mekanism の化学タンクから VG タンクに移す場合は、化学タンクの出力面につないだパイプ面を `PULL` にします。

## 他の MOD の開発環境に追加

別の ForgeGradle プロジェクトから利用する場合は、上記 JAR をそのプロジェクトの `libs` に置きます。[ForgeGradle のローカル MOD 依存関係](https://docs.minecraftforge.net/en/fg-6.x/dependencies/#local-mod-dependencies)

```groovy
repositories {
    flatDir { dirs 'libs' }
}

dependencies {
    implementation fg.deobf('com.kaede.ValineAPI:valineapi-1.20.1:4.1.0')
}
```

利用する MOD の `mods.toml` に以下を追加します。`yourmod` は自分の MOD ID に置き換えてください。

```toml
[[dependencies.yourmod]]
modId="valineapi"
mandatory=true
versionRange="[4.0.0,5.0.0)"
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

## BlockEntity への組み込み

以下は蓄電設備の `BlockEntity` クラス内に追加するコードです。液体とガスも対応するタンク型・ハンドラー型・Capability 定数で公開できます。側面ごとの搬入・搬出制御は `getCapability` で行います。変更通知から `setChanged` を呼び、NBT をワールドに保存します。[Forge Capability の公開とライフサイクル](https://docs.minecraftforge.net/en/1.20.1/datastorage/capabilities/)

```java
private final BigEnergyStorage energy =
      new BigEnergyStorage(Optional.empty(), this::setChanged);
private LazyOptional<BigEnergyHandler> energyCap = LazyOptional.of(() -> energy);

@Override
public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
    if (cap == ValineCapabilities.ENERGY) {
        return energyCap.cast();
    }
    return super.getCapability(cap, side);
}

@Override
public void invalidateCaps() {
    super.invalidateCaps();
    energyCap.invalidate();
}

@Override
public void reviveCaps() {
    super.reviveCaps();
    energyCap = LazyOptional.of(() -> energy);
}

@Override
protected void saveAdditional(CompoundTag tag) {
    super.saveAdditional(tag);
    tag.put("big_energy", energy.serializeNBT());
}

@Override
public void load(CompoundTag tag) {
    super.load(tag);
    energy.deserializeNBT(tag.getCompound("big_energy"));
}
```

隣接設備からは `blockEntity.getCapability(ValineCapabilities.ENERGY, side)` で取得できます。NBT の読み込みでは変更通知を呼びません。容量を指定する場合は、保存済みの量以上にしてください。

## 開発時の検証

`build` はストレージの大容量保存・復元を検証します。専用の GameTest サーバーでパイプを確認するには、Minecraft サーバーの使用条件に同意済みの `eula.txt` を `runGameTests` に置き、`./gradlew runGameTestServer -PmekanismTest` を実行します。Mekanism を入れずに確認する場合は `-PmekanismTest` を外します。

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
