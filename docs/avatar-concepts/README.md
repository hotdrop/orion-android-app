# ORION 球体の造形比較

[Phase 6A](../AvatarPlan.md) の基本デザインには、下記の3案を融合した **D　FUSION** を採用した。画像はすべて造形の参考にするコンセプトアート。初版はPixel 9aで滑らかな動作が報告された。

| A　ORBIT | B　TIDE | C　AXIS |
| --- | --- | --- |
| ![透明な核と細い光の軌道](A-orbit.png) | ![波打つ微粒子と薄い核](B-tide.png) | ![多面体の核と目盛りを刻んだリング](C-axis.png) |
| 透明な核と軌道上の光点が際立つ。縮小時に線が残るかを確認する。 | 粒子の波で呼吸や鼓動を表現できそう。縮小時の粒の潰れと描画負荷を確認する。 | 内部の機構を観察する楽しみがある。目盛りと核が重なったときの見え方を確認する。 |

## D　FUSION — 3案の融合

![透明な核を波状の粒子と目盛り付きのリングが囲む融合案](D-fusion.png)

Aの透明な核の周囲に余白を残し、Bの粒子を外周に沿って波打たせ、Cのリングを異なる角度で交差させた。通常時はこの原画を基準にする。縮小時に光点と軌道を保てるかは実機で確認する。

## FUSIONの感情表現（6種類すべて採用）

![上段左から穏やか、通常、上機嫌。下段左から好奇心、不安、消沈。](FUSION-emotions.png)

| 位置 | 左 | 中央 | 右 |
| --- | --- | --- | --- |
| 上段 | 穏やか。水平なリングと緩やかな波 | 通常。核を中心に交差する軌道 | 上機嫌。核が輝き、粒子が上へ弾ける |
| 下段 | 好奇心。核が右上に寄り、粒子が一点に集まる | 不安。軌道が傾き、波が細かく乱れる | 消沈。核とリングが下がり、上部に余白が生まれる |

原画では外円をシアンに統一した。試作後のフィードバックを受け、アプリでは外円も気分の色に変える。アプリでは原画の下段左と中央の配色を入れ替え、好奇心を黄金色、不安を紫で表す。核の位置、リングの傾き、粒子の流れを造形の基準とする。核の移動量、波の振幅、粒子が飛び出す距離と速度はPhase 6Aの試作で調整する。

### 感情表現の生成条件

組み込みの画像生成ツールに D-fusion.png を参照画像として渡した。

Create ONE immaculate 3:2 landscape concept art comparison sheet for ORION, showing six different emotional states of the EXACT same FUSION holographic orb from the reference. Arrange precisely THREE columns by TWO rows, six equal square cells, perfectly centered, no gridlines. One complete floating orb per cell, diameter 81 percent of cell width with clear navy margins, same viewpoint and magnification. Continuous solid midnight navy background. Pure image only: NO text, labels, letters, numbers, logos, captions, panels, floor, cast shadows or framing. Keep the distinctive transparent spherical glass nucleus and single tiny brilliant pinpoint, finely calibrated translucent intersecting gyroscope ring bands with little ticks and segment highlights, and the undulating mantle of delicate glowing dotted particle filaments of the reference. All retain faint thin broken CYAN outer rim arcs. Strong depth and negative space. No faces, eyes or symbols. Six distinct body language poses of one character, vary the geometry as much as the hue.

TOP LEFT CALM emerald green: breathe out, rings almost horizontal, softly nested, long smooth flowing gently undulating green waves, balanced, quiet.

TOP MIDDLE NORMAL: faithful exact match to the reference pose, crisp mid-intensity cyan blue, tilted bands and visible dark inner space, standard soft rippling cyan wave.

TOP RIGHT EXCITED: intensely radiant electric SKY BLUE and icy white, excited nucleus blooms brightly, rings thrown wide at steep angles, exuberant bright upward bouncing sprays of individual spark particles breaking free of the wave like a fountain, clearly more lively than normal.

BOTTOM LEFT CURIOUS: vivid violet purple, leans toward the upper right, core slightly displaced upper right. Thin rings tilt diagonally together and violet particles stream into ONE small luminous gathering point on the upper right perimeter as if examining something.

BOTTOM MIDDLE UNEASY: golden yellow amber, off-axis rings visibly askew crossing at awkward angles, compressed nervous jagged amber wavelets, off-balance, but still intact.

BOTTOM RIGHT DEPRESSED: soft dim crimson red. Small nucleus distinctly sunk down into the lower third. Rings drawn inward, nearly horizontal and slumped low around it, sparse red particles droop and pool low like hanging strands. Dark empty upper half inside the faint cyan circular rim. Low energy, still legible. Ensure six uncut full circular silhouettes, no overlap.

### Dの生成条件

組み込みの画像生成ツールにA、B、Cの順で参照画像を渡した。

Create a fourth original design for the ORION AI companion, a synthesis of these three visual references in ONE beautifully coherent luminous hovering 3D entity. Square, perfectly centered, complete orb diameter 80% of image, empty very dark midnight navy backdrop matching the references, cyan and icy blue light only. No labels or typography. Use reference 1 ORBIT specifically for the clear refractive hollow glass sphere nucleus, nearly a third the diameter of the whole entity, with its tiny brilliant suspended blue-white point of light. Keep clear dark space immediately around that transparent nucleus so it is visually distinct. Use reference 2 TIDE to form a living translucent mantle around it: hundreds of discrete cyan pinpricks in fine rippling pleated ribbons, gracefully flowing from upper left around the far side and emerging at lower right; bright crests and dark transparent troughs. Use reference 3 AXIS for three fine, exquisitely calibrated, translucent gyroscopic ring bands with engraved luminous tick marks and intermittent rectangular segments on different inclined axes weaving through the particle waves. One prominent ring sweeps around the lower front and then dims behind the core. Other rings tilt high, wrapping around the sphere so the motion is legible without obscuring the center. A few broken cyan rim arcs. Show strong 3D depth using foreground highlights, occlusion and faint far arcs, precise antialiased microdetails, restrained glow. Clear hierarchy, breathing room; composed, curious, alive, a delicate equilibrium of a living energy field and an exquisitely engineered machine. No polygonal core, face, eyes, metal, logos, lettering, UI, surrounding stars, floor, stand, flare, montage or comparison sheet.

## A〜Cの生成条件

組み込みの画像生成ツールを使用。以下の共通文に各案の文を続けて生成した。

Original ORION Android AI companion concept art. Square 1:1, exactly ONE front-facing 3D spherical light entity, centered and entirely visible, outer diameter 76% canvas width, floating alone against a completely blank uninterrupted uniform almost-black deep midnight navy #040C1A. A calm, curious, intelligent presence, non-anthropomorphic. Holographic emissive cyan-blue and ice-blue light only, precise optical occlusion with brighter near arcs and fading far arcs, beautiful restrained bloom, transparent center, dark negative space, exquisite premium sci-fi instrument design. Readable iconic silhouette for a mobile UI. No lettering, HUD around it, logo, labels, human, eye, face, landscape, stars in background, ground, stand, shadow, lens flare or watermark.

A / ORBIT. A minimalist kinetic sculpture, three ultra clear continuous luminous hairline circular hoops like a tilted gyroscope rotating about three different axes, enveloping a clear glass marble core about 32% of orb diameter with a tiny bright suspended light. Some arcs thicker with a brilliant leading edge, a handful of bright pinpricks riding the tracks, lots of open space, quiet elegant, no mechanical detail.

B / TIDE. An organic breathing orb of light composed of thousands of individually resolved cyan point particles flowing in fine rippling ribbons like folded bioluminescent ocean currents across a spherical surface. Densely pleated luminous wavefronts alternate with transparent gaps, unveiling a hollow softly glowing spherical nucleus. Two fine oblique elliptical orbit threads barely visible through the waves. Fluid and alive, delicate asymmetry, no mechanical detail.

C / AXIS. A precision holographic armillary sphere. Six broken annular bands in 3D with varying widths, fine calibrated tick marks, faint concentric wire traces and rectangular light segments. Three distinct oblique planes enclosing a small transparent faceted icosahedral lattice nucleus with luminous nodes. Dense but controlled and extremely crisp, dark gaps between bands. Tiny motes of suspended light, no solid metal. No text or numbers.
