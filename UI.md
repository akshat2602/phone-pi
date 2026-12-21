# Native integration interfaces

All classes in `dev.piremote` in `android/app/src/main/java/dev/piremote`.
Root provides full available size with real system/IME padding (minimum top 44dp,
bottom 28dp unless IME). Sheets overlay edge-to-edge via separate window.
Use dp/sp for reference px, fractional sizes via `Double`. CSS names and Lucide
icon strings unchanged. Shared composables:

```kotlin
val pi: PiColors // composable getter: paper, ink, sub, selected, soft, field,
// validation, failure, failureTitle, green, positive, negative, line, dot (Color)
val inter: FontFamily
val jet: FontFamily
@Composable fun PiTheme(mode:String, content:@Composable ()->Unit) // system/light/dark/oled
@Composable fun Label(text:String, modifier:Modifier=Modifier, size:Double=16.0,
    weight:Int=400, color:Color=pi.ink, mono:Boolean=false, maxLines:Int=Int.MAX_VALUE,
    tracking:Double=-.018, height:Double=1.22, align:TextAlign=TextAlign.Start)
@Composable fun Glyph(name:String, size:Int=20, color:Color=pi.ink, modifier:Modifier=Modifier)
// "pi" for the Pi mark
@Composable fun IconBtn(name:String,label:String,modifier:Modifier=Modifier,
    color:Color=pi.ink,enabled:Boolean=true,onClick:()->Unit)
@Composable fun Wide(text:String,icon:String?=null,modifier:Modifier=Modifier,
    enabled:Boolean=true,secondary:Boolean=false,onClick:()->Unit)
@Composable fun Item(icon:String,title:String,subtitle:String="",end:String?=null,
    enabled:Boolean=true,onClick:()->Unit) // end icon
@Composable fun Sheet(title:String,dismiss:()->Unit,content:@Composable ColumnScope.(() -> Unit)->Unit)
@Composable fun Bar(back:()->Unit,title:String,actions:@Composable RowScope.()->Unit={})
fun Modifier.press(label:String,enabled:Boolean=true,onClick:()->Unit):Modifier
```

Screens receive `ui: RemoteUi` (created by MainActivity); properties:
`state:RemoteState` (host, ip, phase, error, busy, snapshot:JSONObject?),
`online:Boolean`, `host:String`, `project:String`, `sessions:List<JSONObject>`,
`chat:JSONObject` (selected only), `id:String`, `draft:String`, `mode:String` (theme).
`fun JSONArray?.objects():List<JSONObject>`. Methods:

```kotlin
fun edit(text:String,replacedFrom:Int=Int.MAX_VALUE)
fun select(id:String?)
fun route(name:String,file:String?=null) // chat, review, tree, context, library, gestures, workspace
fun panel(name:String) // "" dismiss, host, models, permission, run, menu
fun theme(mode:String)
fun toast(text:String)
fun retry()
fun forget()
fun pair(raw:String)
fun command(action:String,body:JSONObject=JSONObject(),done:(JSONObject)->Unit={})
// includes selected id automatically if not specified; done on success, errors handled centrally
suspend fun upload(bytes:ByteArray,mime:String):String
```

Screens `@Composable fun PairPage(ui:RemoteUi)`, `HostSheet(ui:RemoteUi,dismiss:()->Unit)`,
`OfflineBanner(ui:RemoteUi)`, `Workspace(ui:RemoteUi)`, `Chat(ui:RemoteUi,titleMotion:GraphicsLayerScope.()->Unit)`,
`Review(ui:RemoteUi)`, `Tree(ui:RemoteUi,titleMotion:GraphicsLayerScope.()->Unit)`, `ContextPage(ui:RemoteUi)`,
`Library(ui:RemoteUi)`, `Gestures(ui:RemoteUi)`, `ChatSheet(ui:RemoteUi,name:String,dismiss:()->Unit)`.
Chat owns placement of `Composer(ui:RemoteUi,modifier:Modifier,suggestions:(Boolean)->Unit)` and `OfflineBanner`.
Workspace includes OfflineBanner. Root handles routes, back, panels, errors, theme.

`ui.expanded:Boolean`, `ui.expand(value:Boolean)` control editor (Chat hides bar/thread/overview
when expanded); `ui.attachments:List<String>`, `ui.attach(ids:List<String>)` are uploaded
IDs per draft. `ui.editFor(id:String,text:String,images:List<String>)` for fork drafts.
`ui.fork(entryId:String)` sends fork and opens draft, `ui.panel("models")` opens model selector.
For `@` and `/` suggestions use `paths` and `resources` in PROTOCOL.md.
