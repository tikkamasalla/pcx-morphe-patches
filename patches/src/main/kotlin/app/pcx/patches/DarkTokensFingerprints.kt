package app.pcx.patches

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method

/** PcxColorV2(PcxColorV2Data): the constructor that assigns every colour of the PC Express theme. */
internal object PcxColorV2ConstructorFingerprint : Fingerprint(
    definingClass = "Lcom/loblaw/sdui/sdk/theme/generated/pcx/PcxColorV2;",
    name = "<init>",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size == 1 && m.parameterTypes[0] == "Lcom/loblaw/sdui/sdk/theme/generated/pcx/PcxColorV2Data;" },
)

/** androidx.compose.foundation.BackgroundKt.background(Modifier, long color, Shape): static b(s, J, Q). */
internal object ComposeBackgroundFingerprint : Fingerprint(
    definingClass = "Landroidx/compose/foundation/a;",
    name = "b",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size == 3 && m.parameterTypes[1] == "J" },
)

/** AndroidTextPaint.setColor(long) (m1.e.d): every Compose text colour goes through it. */
internal object ComposeTextPaintColorFingerprint : Fingerprint(
    definingClass = "Lm1/e;",
    name = "d",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size == 1 && m.parameterTypes[0] == "J" },
)

/** Base fragment onResume (navigation.l): window.setStatusBarColor(getColor(R.color.black)). */
internal object FragmentStatusBarFingerprint : Fingerprint(
    definingClass = "Lcom/loblaw/common/android/navigation/l;",
    name = "onResume",
)

/** BlendModeColorFilter (B0.l.<init>(long color, int blendMode)): Compose ColorFilter.tint, used for Icon tints. */
internal object ComposeTintFilterFingerprint : Fingerprint(
    definingClass = "LB0/l;",
    name = "<init>",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size == 2 && m.parameterTypes[0] == "J" && m.parameterTypes[1] == "I" },
)

/** LDApp.onCreate(): the Application entry point. */
internal object LdAppOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/loblaw/common/LDApp;",
    name = "onCreate",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.isEmpty() },
)

/** AppCompatDelegateImpl.applyDayNight(boolean, boolean) (m.x.n): picks the night mode from the delegate or the static default. */
internal object AppCompatApplyDayNightFingerprint : Fingerprint(
    definingClass = "Lm/x;",
    name = "n",
    returnType = "Z",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size == 2 && m.parameterTypes.all { it == "Z" } },
)

/** PcExpressToolbar.setupCart(View.OnClickListener): inflates the cart button into the toolbar's right_layout. */
internal object ToolbarSetupCartFingerprint : Fingerprint(
    definingClass = "Lca/loblaw/pizazz/component/widget/PcExpressToolbar;",
    name = "setupCart",
)

/** AppCompatActivity.attachBaseContext(Context) (m.j): attachBaseContext2 is inlined here and reads the default night mode itself. */
internal object AppCompatAttachBaseContextFingerprint : Fingerprint(
    definingClass = "Lm/j;",
    name = "attachBaseContext",
)

/** PcExpressFulfillmentConfigurationItem(Context, AttributeSet): reads textColor / placeholderTextColor with hard-coded defaults. */
internal object FulfillmentItemConstructorFingerprint : Fingerprint(
    definingClass = "Lcom/loblaw/feature/fulfillment/widget/PcExpressFulfillmentConfigurationItem;",
    name = "<init>",
    custom = { m: Method, _: ClassDef -> m.parameterTypes.size >= 2 && m.parameterTypes[0] == "Landroid/content/Context;" },
)

/** Sticky day header of the delivery-time picker (bg.e, an ItemDecoration): onDrawOver draws a never-attached copy of the header view into the list's canvas. */
internal object StickyHeaderDrawFingerprint : Fingerprint(
    definingClass = "Lbg/e;",
    name = "onDrawOver",
)
