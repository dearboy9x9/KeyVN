# Keep native methods
-keepclassmembers class * {
    native <methods>;
}

# Keep classes that are used as a parameter type of methods that are also marked as keep
# to preserve changing those methods' signature.
-keep class helium314.keyboard.latin.dictionary.Dictionary
-keep class helium314.keyboard.latin.NgramContext
-keep class helium314.keyboard.latin.makedict.ProbabilityInfo

# Keep exp4j math evaluator classes intact under R8
-keep class net.objecthunter.exp4j.** { *; }

# Keep iOS Key VN feature classes intact under R8 release minification
-keep class helium314.keyboard.latin.utils.MathEvaluator { *; }
-keep class helium314.keyboard.latin.utils.TranslateHelper { *; }
-keep class helium314.keyboard.latin.utils.TranslateHelper$* { *; }
-keep class helium314.keyboard.latin.utils.AiProofreadHelper { *; }
-keep class helium314.keyboard.latin.utils.AiProofreadHelper$* { *; }
-keep class helium314.keyboard.latin.utils.UpdateChecker { *; }
-keep class helium314.keyboard.latin.utils.UpdateChecker$* { *; }
-keep class helium314.keyboard.viettelex.VietTelexCombiner { *; }
-keep class helium314.keyboard.viettelex.VietTelexCombiner$* { *; }
-keep class helium314.keyboard.viettelex.VietTelexSlipFixer { *; }
-keep class helium314.keyboard.viettelex.VietTelexSlipFixer$* { *; }
-keep class helium314.keyboard.viettelex.VietCommonSyllables { *; }
-keep class helium314.keyboard.viettelex.PersonalShortcutExpander { *; }
-keep class helium314.keyboard.viettelex.PersonalShortcutExpander$* { *; }
-keep class helium314.keyboard.latin.ClipSnapshot { *; }
-keep class helium314.keyboard.latin.DeletedClipSuppressor { *; }
-keep class helium314.keyboard.latin.DeletedClipSuppressor$* { *; }
-keep class helium314.keyboard.latin.ClipboardDeletionController { *; }

# after upgrading to gradle 8, stack traces contain "unknown source"
-keepattributes SourceFile,LineNumberTable
-dontobfuscate
