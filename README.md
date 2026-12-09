# TaCZ Precision (`tacz_precision`)

TACZ（Timeless and Classics Zero）の弾について、次の3つを行う Forge 1.20.1 用 MOD。

1. **プレイヤーの部位ヒットボックス**：頭・胴・右腕・左腕・右脚・左脚の6つの向き付きの箱（OBB）で判定する。プレイヤー以外のモブは TACZ の AABB 判定のまま。
2. **高速弾のレイキャスト（ヒットスキャン）**：弾速がしきい値以上の弾は、最初のサーバーtickで射程全体を直線のレイで判定する。遅い弾（ロケットなど）は従来どおり飛ぶ。
3. **ラグ補正**：直近Ntick分のプレイヤーのポーズを記録し、撃った人の ping ＋ 描画の補間の遅れ（約2.5tick）の分だけ巻き戻して判定する。

1 と 2 は同じ判定処理（`EntityUtil#getHitResult` の差し替え → `PlayerHitTester`）を通るので、どちらの経路でも結果は同じになる。

- 前提：Minecraft 1.20.1 / Forge 47.x / Java 17 / TACZ 1.1.4 以降（開発は 1.1.7-hotfix）
- サーバーとクライアントの両方に入れる（判定はサーバー側だけで完結。クライアント側は debugRender 用）
- [TaCZ] Bullet Improvement、Accurate Hitboxes とは併用しない
- ライセンス：0BSD

## TACZ ソースの確認結果（Mixin の差し込み先）

TACZ 1.1.7-hotfix の jar（CurseForge file 7401617）を逆コンパイルして確認。1.1.4-hotfix / 1.1.5 / 1.1.6 / 1.1.6-hotfix / 1.1.7 / 1.2.0-hotfix の jar でも、下の名前と引数が同じであることを `javap` で確認した。

| 用途 | クラス・メソッド（引数） | この MOD での使い方 |
|---|---|---|
| 弾の毎tick処理 | `com.tacz.guns.entity.EntityKineticBullet#tick()` → `protected void onBulletTick()` | `onBulletTick` の HEAD。最初のサーバーtickで高速弾ならレイキャストして、以降の判定をキャンセル |
| エンティティ探索 | `com.tacz.guns.util.EntityUtil#findEntityOnPath(Projectile, Vec3, Vec3)`（貫通1 or 爆発）／`#findEntitiesOnPath(Projectile, Vec3, Vec3)`（貫通>1） | 中の `Level#getEntities(Entity, AABB, Predicate)` を Redirect。巻き戻しで位置がずれたプレイヤーも候補に加える |
| 1体ごとの当たり判定 | `protected static EntityKineticBullet.EntityResult EntityUtil#getHitResult(Projectile, Entity, Vec3, Vec3)` | HEAD でプレイヤーなら部位判定に差し替え。レイキャストからも Invoker で呼ぶ |
| ヘッドショット判定 | 同 `getHitResult` 内。`HeadShotAABBConfigRead.getAABB(entityId)` があればそれ、なければ `eyeHeight ± 0.25` | プレイヤーは「頭の OBB に当たった」= ヘッドショット |
| 着弾（エンティティ） | `protected void EntityKineticBullet#onHitEntity(TacHitResult, Vec3, Vec3)` | レイキャストから Invoker で呼ぶ。ダメージ、`EntityHurtByGunEvent.Pre/Post`、`EntityKillByGunEvent`、ヒット通知は TACZ のまま |
| 着弾（ブロック） | `protected void EntityKineticBullet#onHitBlock(BlockHitResult, Vec3, Vec3)` | 同上。`AmmoHitBlockEvent`、弾痕、着火、爆発は TACZ のまま |
| 命中結果 | `com.tacz.guns.util.TacHitResult(EntityKineticBullet.EntityResult)` | コンストラクタの TAIL で命中部位を写す（TACZ は headshot だけ写すため） |
| ブロックのレイ | `com.tacz.guns.util.block.BlockRayTrace#rayTraceBlocks(Level, ClipContext)` | そのまま使う（`pass_through_blocks` と `tacz:bullet_ignore` タグが効く） |
| 弾速 | `getDeltaMovement()`（ブロック/tick）。発射時 `speed(m/s) × GLOBAL_BULLET_SPEED_MODIFIER / 20` で設定される（`ModernKineticGunScriptAPI`） | `× 20` して m/s に戻し、`raycastSpeedThreshold` と比べる |
| 貫通数 | `private int pierce`（`GunProperties.PIERCE`、最低1） | Accessor で読み書き。TACZ と同じく命中ごとに -1 |
| 爆発の有無 | `private boolean explosion` | Accessor で読む |
| 射程 | `private int life`（tick）、`private float friction` | 飛距離 = 等比級数 `v(1-(1-f)^life)/f`。`raycastMaxDistance` で上限 |
| 伏せ | `LivingEntityCrawl` が `Player#setForcedPose(Pose.SWIMMING)` を設定 | `getPose()` = SWIMMING（バニラの這いと同じ描画）として扱う |
| 三人称の構え | `ThirdPersonManager` の `default` アニメーション（`HumanoidModel#setupAnim` TAIL） | 同じ式で腕の OBB を作る。`IGunOperator#getSynAimingProgress()` を使う |
| TACZ のラグ補正 | `com.tacz.guns.util.HitboxHelper`（AABB 履歴、`server_hitbox_latency_fix`）を `getHitResult` 内の `getFixedBoundingBox` で使用 | 部位判定が有効なとき、プレイヤーにはこの MOD の補正だけを使う（`getHitResult` ごと差し替えるので二重にならない）。モブには TACZ の処理がそのまま効く |

### ほかの判断

- **レイキャストのタイミング**：弾の生成直後（`addFreshEntity` の時点）ではなく、最初のサーバーtickの `onBulletTick` で行う。スポーンパケットが送信済みなので、TACZ のヒット通知（弾のIDを含む）がそのまま使え、TACZ が本来1回目の判定をするタイミングとも同じになる（遅延は増えない）。
- **弾道の見た目**：レイキャスト後も弾エンティティは当たり判定なしでレイの終点まで飛ばし、そこで消す（エンティティに当たった場合）。ブロックに当たった場合は TACZ の `onHitBlock` が弾を消すので、クライアントの弾は早めに消える（弾痕は正しい位置に出る）。
- **未読み込みのチャンク**：レイは読み込まれていないチャンクの手前で止める（チャンクを読み込ませない）。

## 部位ヒットボックス

寸法はバニラの人型モデル（頭 8×8×8px、胴 8×12×4px、腕・脚 4×12×4px、1px = 1/16 ブロック）に、プレイヤーの描画スケール 0.9375 を掛けたもの。描画処理を式で再現している（`PlayerHitboxModel`）。

- 使う値：`yBodyRot`、`yHeadRot`、`xRot`、`getPose()`（立ち／しゃがみ／泳ぎ・這い・TACZの伏せ）、`getSwimAmount`、腕と脚の振り（walkAnimation 相当）、乗車、エリトラ、手に持っている物、TACZ の構え
- 腕と脚の振りは、サーバーでは walkAnimation が更新されないことがあるので、記録時に `LivingEntity#calculateEntityAnimation` と同じ式で自前に計算する
- 対象外（近似）：腕の揺れ（bob）、Player Animator 等のクライアントだけのアニメーション、`minigun` など default 以外の TACZ 三人称アニメーション、エリトラ時の体のひねり
- 寝ている・死亡アニメ中・トライデントの回転中は、TACZ の通常の AABB 判定に戻す

判定の流れ：AABB を 1.0 ブロック広げた箱で大まかに判定 → 当たったときだけ6つの OBB とレイの交差判定（スラブ法）→ 一番近い部位を採用。

## 設定

### `serverconfig/tacz_precision-server.toml`（ワールドごと）

| キー | 既定値 | 内容 |
|---|---|---|
| `hitbox.enablePlayerPartHitbox` | true | プレイヤーの部位判定 |
| `hitbox.rayRadius` | 0.0 | 弾の太さ（半径、ブロック）。部位の箱を各辺この分だけ広げて判定する。0 は細い線で、TACZ 本体のエンティティ判定と同じ。0.03125 で TACZ の弾エンティティの幅（0.0625）と同じ太さ。プレイヤーの部位判定だけで、ブロックとほかのエンティティは線のまま。ヒットスキャンと普通の弾の両方に効く |
| `raycast.enableRaycast` | true | 高速弾のレイキャスト |
| `raycast.raycastSpeedThreshold` | 200.0 | しきい値（m/s。銃データの `speed` と同じ単位。アタッチメントと TACZ の全体倍率を掛けた後の値） |
| `raycast.raycastMaxDistance` | 256.0 | レイの最大長（ブロック） |
| `raycast.excludeExplosive` | true | 爆発する弾は弾速に関係なくレイキャストしない |
| `damage.head` / `body` / `arm` / `leg` | 1.0 / 1.0 / 0.8 / 0.8 | 部位ごとのダメージ倍率（基礎ダメージに掛ける。頭は TACZ のヘッドショット倍率にさらに掛かる） |
| `lagCompensation.enableLagCompensation` | true | ラグ補正 |
| `lagCompensation.lagCompensationMaxTicks` | 20 | 記録する tick 数＝巻き戻しの上限 |
| `lagCompensation.interpolationTicks` | 2.5 | ping に足して巻き戻す tick 数。クライアントは他プレイヤーの位置を3tickかけて補間するので、画面上のモデルはサーバーの最新位置より平均約2.5tick遅れている |

### `config/tacz_precision-client.toml`

| キー | 既定値 | 内容 |
|---|---|---|
| `debugRender` | false | 各プレイヤーの部位 OBB を線で描く。ヒットスキャンのレイ（白線）、命中点（十字）、その弾の判定に使った巻き戻し後の部位の箱（暗い色の箱）も5秒間表示する。ゲーム内で `/tacz_precision_debug` でも切り替えられる |

線の色：頭=赤、胴=黄、右腕=青、左腕=水色、右脚=緑、左脚=ピンク。自分の分は三人称視点（F5）で見える。

## ゲームルール

| ルール | 既定値 | 内容 |
|---|---|---|
| `taczPrecisionHeadScale` | 100 | 頭の当たり判定の大きさ（%）。10〜100（＝0.1倍〜1倍）。首の付け根（頭の底面の中心）を基準に各辺を縮める。範囲外の値は 10〜100 に丸める |

ゲームルールは整数か真偽値しか持てないので、倍率はパーセントで指定する（例：`/gamerule taczPrecisionHeadScale 50` で 0.5 倍）。値はクライアントに送られ、debugRender の頭の線も同じ大きさになる。

## テスト用コマンド（OP権限 2 以上）

| コマンド | 内容 |
|---|---|
| `/tacz_precision dummy spawn [名前]` | 自分の位置・向きにダミープレイヤーを出す（名前の既定は `Dummy`） |
| `/tacz_precision dummy remove <名前>` / `remove all` | ダミーを消す |
| `/tacz_precision dummy pose <名前> stand\|crouch\|crawl` | 立ち／しゃがみ／這い（伏せ） |
| `/tacz_precision dummy move <名前> true\|false` | 体の向きに対して左右に ±3 ブロック往復させる（腕と脚の振り、ラグ補正の確認用） |
| `/tacz_precision dummy look <名前> <yaw> <pitch>` | 向きを変える |
| `/tacz_precision dummy hold <名前>` | 自分のメインハンドの物をコピーして持たせる（TACZ の銃なら構えのポーズになる） |
| `/tacz_precision lagtest <ms>` | 撃った人の ping に擬似遅延を足す（0 で解除、再起動でも 0 に戻る）。シングルプレイでもラグ補正の巻き戻しを試せる |
| `/tacz_precision_debug` | （クライアント）debugRender の切り替え |

- ダミーは本物の `ServerPlayer` を、どこにもつながっていない接続でサーバーに参加させたもの。部位判定・ラグ補正の記録・TACZ のダメージとイベントが実プレイヤーと同じ経路を通る。タブリストにも出る。
- 撃たれても体力は減らない（被弾の処理・ノックバック・hitlog はそのまま）。`/kill` や奈落など無敵を貫通するダメージでは倒れ、約1秒後に同じ名前・場所・ポーズ・持ち物で出し直す。
- サーバーを止めると消える（ワールドには残らない）。プレイヤーデータは `playerdata/` に名前から作った UUID で保存される。
- `lagtest` で遅延を足すと、判定は過去の位置で行われる。画面上の位置との差を見るには `move true` で動かしたダミーを撃つ。debugRender の明るい線は今の位置、ヒットスキャンで撃ったときの暗い色の箱は判定に使った巻き戻し後の位置。

## 自動テスト

```
./gradlew runGameTestServer
```

ダミーの生成、立ちで頭に当たること、`taczPrecisionHeadScale` を 10 にすると頭の端が外れること、範囲外の値が丸められること、這いでの当たり方、倒されたあとの復活と削除を確認して終了する。

## ビルド

```
./gradlew build
```

`build/libs/tacz_precision-1.0.0.jar` ができる。
