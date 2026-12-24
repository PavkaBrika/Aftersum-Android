# 3D-иллюстрации DebtBook

При генерации новой или обновлении существующей 3D-иконки DebtBook используй мастер-промпт ниже. Подставь описание в `SUBJECT`. Приложи [исходный замок](https://github.com/PavkaBrika/Aftersum-Android/blob/34b90f31ea5419eb90a842549d7d7fb510ab8586/app/src/main/res/drawable-nodpi/settings_lock.png) как референс ракурса, материалов и света. Цвет бери из таблицы. Для набора сохраняй один и тот же референс во всех запросах.

## Палитра карточек настроек

| Роль в Bubble | Светлая тема | Тёмная тема |
| --- | --- | --- |
| Акцент `action` | `#204D39` | `#C5E8AC` |
| `mint` | `#DBEDCD` | `#314E39` |
| Фон карточки `fill` | `#E7EBEE` | `#29343B` |
| Поверхность секции `paper` | `#FFFFFF` | `#1C2329` |

Это палитра [варианта 09](plans/aftersum-teal.md#green). Её значения заданы в [BubbleColors.kt](../app/src/main/java/com/breckneck/debtbook/core/ui/theme/BubbleColors.kt). [Исходники](../design/bubble/art/settings/) · [Проверка на Android](../design/five-tabs/variants/09-green-android17/). Для [колокольчика](../app/src/main/res/drawable-nodpi/settings_reminders.png) сохранён готовый PNG из основной ветки. Оба фона в таблице нужны для проверки одного комплекта PNG. При обновлении меняй цвет акцентного материала существующего объекта, сохраняя его пропорции, светотень и нейтральные поверхности.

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
- Use deep green #204D39 as the base accent material, with mint #C5E8AC
  for light accents and pale mint #DBEDCD for soft transitions as needed.
  Use the reference for geometry, lighting and material and color.
- Secondary material: warm off-white #F5F5F2. Preserve its natural shading.
- For updates, preserve the existing accent placement and area.
  For new subjects, aim for roughly 30–40% accent coverage.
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
| Тема | A thick upright circular disk with off-white and green halves and embossed sun and crescent moon symbols in the opposite color. |
| Валюта | Two overlapping coins, an off-white rear coin with an embossed green euro symbol and a green front coin with an embossed off-white dollar symbol. |
| Напоминания | A tilted off-white bell with a green clapper and two short rounded green sound marks above its right side. |
| Язык | A round warm off-white globe with a few thick raised deep green curved meridians and latitude bands and a small solid deep green speech bubble overlapping its lower right side. No flags, no lettering, no land masses, no text, no stand. |
| Резервная копия | A rounded off-white cloud with a green circular badge and two embossed off-white sync arrows at the bottom right. |
| PIN и биометрия | A rounded padlock with a deep green face, a warm off-white shackle and an embossed off-white fingerprint. |

## Подготовка для Android

Экспортируй карточные иллюстрации в PNG с альфа-каналом, 384 × 320 px. Проверь, что у объектов сопоставим визуальный масштаб, а прозрачные поля оставляют отступ от нижнего и правого краёв карточки. Ресурсы лежат в `app/src/main/res/drawable-nodpi/`. Один комплект используется в обеих темах.

Открой вкладку «Настройки» и проверь читаемость символов в обеих темах. Изображения темы и валюты занимают 96 × 80 dp, а напоминаний, языка, резервной копии и защиты входа — 108 × 90 dp. При масштабе шрифта выше 130% ширина изображений в широких карточках уменьшается до 78 dp.
