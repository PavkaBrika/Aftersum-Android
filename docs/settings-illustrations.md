# 3D-иллюстрации DebtBook

При генерации новой или обновлении существующей 3D-иконки DebtBook используй мастер-промпт ниже. Подставь описание в `SUBJECT` и приложи [готовый замок](../app/src/main/res/drawable-nodpi/settings_lock.png) как референс ракурса, материалов и света. Для набора сохраняй один и тот же референс во всех запросах.

## Палитра карточек настроек

| Роль в Bubble | Светлая тема | Тёмная тема |
| --- | --- | --- |
| Акцент `action` | `#204D39` | `#C5E8AC` |
| `mint` | `#DBEDCD` | `#314E39` |
| Фон карточки `fill` | `#E9EDE2` | `#2C3B30` |
| Поверхность секции `paper` | `#FFFEF8` | `#243128` |

Эти значения берутся из [BubbleColors.kt](../app/src/main/java/com/breckneck/debtbook/core/ui/theme/BubbleColors.kt). В общей схеме Material 3 акцент `tertiary` задан как `#2E6F5E` в светлой и `#8AD8C4` в тёмной теме. Для иллюстраций карточек используй Bubble.

## Мастер-промпт

```text
Create a premium minimalist 3D icon illustration for a modern personal finance
mobile application called DebtBook.

SUBJECT: [DESCRIBE THE OBJECT HERE]

Visual style:
- Soft 3D claymorphism with a premium, modern fintech aesthetic.
- Smooth, rounded, slightly chunky geometric shapes.
- Matte, satin-like surfaces resembling high-quality soft-touch plastic.
- Subtle ambient occlusion, gentle contact shadows and realistic soft lighting.
- Minimal geometry with clearly recognizable silhouettes.
- One primary object, with at most one small secondary element.
- No unnecessary decorations, particles, sparkles, floating ornaments or complex compositions.
- Elegant, playful but mature, suitable for a professional finance app.

Camera and composition:
- Orthographic camera with a subtle three-quarter perspective.
- All objects must face toward the viewer's left, with their right side slightly visible.
- Consistent camera angle across every illustration: approximately 25° horizontal
  rotation and 15° elevation, with zero roll.
- Object centered with generous empty space.
- Designed for placement in the bottom-right corner of a rectangular settings card.
- Readable and recognizable at small mobile UI sizes.
- If provided, use the existing padlock illustration as the style and camera reference.

Colors:
- DebtBook Bubble accents: forest green #204D39 (light theme) and soft green
  #C5E8AC (dark theme). For one illustration that works in both themes, use
  forest green for readable details and soft green or pale sage #DBEDCD for the body.
- Secondary color: warm off-white #F5F5F2 or the warmer Bubble paper #FFFEF8.
- Accent color should cover approximately 30–40% of the object.
- Remaining surfaces should use neutral off-white and subtle shades of the accent color.
- Avoid purple and lavender unless explicitly included in the application's actual palette.
- Avoid excessive saturation and strong color gradients.

Rendering:
- High-quality Blender / Cinema 4D style product rendering.
- Soft studio lighting from the upper-left.
- Smooth bevels and soft highlights.
- Subtle material depth without glossy reflections.
- Clean silhouette with realistic thickness.
- Transparent background (PNG with alpha). Keep the cutout free of halos and floor shadows.
- No text, no labels, no borders, no background panels, no UI mockups.
  Allow a semantic glyph only if requested in the subject.

Consistency requirements:
Every illustration in this series must use exactly the same camera orientation,
material properties, lighting direction, object scale, color palette, shadow
softness and rendering style.

The final result should look like part of one cohesive, professionally designed
3D icon family.
```

| Настройка | Описание для `SUBJECT` |
| --- | --- |
| Тема | A thick upright circular disk with light and sage halves and embossed sun and crescent moon symbols. |
| Валюта | Two thick overlapping coins with parallel faces, an embossed euro symbol on the rear coin and an embossed dollar symbol on the front coin. |
| Резервная копия | A single rounded three-lobed sage cloud with an embossed upload arrow. |
| PIN и биометрия | A rounded sage padlock with a warm off-white shackle and a simple embossed fingerprint. |

## Подготовка для Android

Экспортируй карточные иллюстрации в PNG с альфа-каналом, 384 × 320 px. Проверь, что у объектов сопоставим визуальный масштаб, а прозрачные поля оставляют отступ от нижнего и правого краёв карточки. Ресурсы лежат в `app/src/main/res/drawable-nodpi/`. Один комплект используется в обеих темах.

Открой вкладку «Настройки» и проверь читаемость символов в обеих темах. В прототипе изображения темы и валюты занимают 96 × 80 dp, а резервной копии и защиты входа — 108 × 90 dp. При крупном системном шрифте ширина изображений в широких карточках уменьшается до 78 dp.
