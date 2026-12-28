package xyz.aevorin.faridtili

/** Translates app-owned interface copy only; checklist content and server responses stay untouched. */
fun tr(bangla: Boolean, english: String): String {
    if (!bangla) return english
    return (translations[english] ?: english).replace("\u0000", "")
}

private val translations = mapOf(
    "Language" to "ভাষা", "Sign out" to "সাইন আউট", "Enable Edit Mode" to "সম্পাদনা মোড চালু করুন",
    "Disable Edit Mode" to "সম্পাদনা মোড বন্ধ করুন", "Enable Edit Mode?" to "সম্পাদনা মোড চালু করবেন?",
    "Editing controls for checklists, phases, sections, and items will be shown." to "চেকলিস্ট, ধাপ, বিভাগ ও আইটেম সম্পাদনার নিয়ন্ত্রণ দেখানো হবে।",
    "Enable" to "চালু করুন", "Switch to dark mode" to "ডার্ক মোড চালু করুন", "Switch to light mode" to "লাইট মোড চালু করুন",
    "Save" to "সংরক্ষণ", "Delete" to "মুছুন", "AGM year" to "এজিএম বছর", "Name" to "নাম", "Name (optional)" to "নাম (ঐচ্ছিক)",
    "Edit year" to "বছর সম্পাদনা", "Create blank checklist" to "খালি চেকলিস্ট তৈরি করুন", "Delete checklist" to "চেকলিস্ট মুছুন",
    "Delete checklist?" to "চেকলিস্ট মুছবেন?", "Enter a valid year" to "সঠিক বছর লিখুন", "No connection" to "সংযোগ নেই",
    "AGM compliance checklists" to "এজিএম কমপ্লায়েন্স চেকলিস্ট", "Create a separate, empty checklist for each AGM year, then add and manage its items and sections." to "প্রতিটি এজিএম বছরের জন্য আলাদা খালি চেকলিস্ট তৈরি করে আইটেম ও বিভাগ পরিচালনা করুন।",
    "Your AGM years" to "আপনার এজিএম বছরসমূহ", "No checklists yet" to "এখনও কোনো চেকলিস্ট নেই", "checklists" to "টি চেকলিস্ট",
    "Edit year" to "বছর সম্পাদনা", "complete" to "সম্পন্ন", "Search tasks, laws, responsible persons," to "কাজ, আইন ও দায়িত্বপ্রাপ্ত ব্যক্তি খুঁজুন",
    "Menu" to "মেনু", "Print" to "প্রিন্ট", "Annual General Meeting (AGM) Compliance Checklist" to "বার্ষিক সাধারণ সভা (এজিএম) কমপ্লায়েন্স চেকলিস্ট",
    "Loading…" to "লোড হচ্ছে…", "Overall progress" to "সামগ্রিক অগ্রগতি", "Add item" to "আইটেম যোগ করুন", "Saving…" to "সংরক্ষণ হচ্ছে…",
    "Saved" to "সংরক্ষিত", "Not saved" to "সংরক্ষণ হয়নি", "Changed elsewhere. Reloading." to "অন্যত্র পরিবর্তিত হয়েছে। পুনরায় লোড হচ্ছে।",
    "Mark as not done" to "অসম্পন্ন হিসেবে চিহ্নিত করুন", "Mark as done" to "সম্পন্ন হিসেবে চিহ্নিত করুন", "Deadline" to "সময়সীমা", "Due" to "নির্ধারিত তারিখ",
    "Completed" to "সম্পন্ন হয়েছে", "Responsible" to "দায়িত্বপ্রাপ্ত", "Note" to "নোট", "Edit all item fields" to "আইটেমের সব তথ্য সম্পাদনা",
    "Delete item?" to "আইটেম মুছবেন?", "will be permanently deleted." to "স্থায়ীভাবে মুছে যাবে।", "No items yet" to "এখনও কোনো আইটেম নেই",
    "completed" to "সম্পন্ন", "items" to "টি আইটেম", "All" to "সব", "Pending" to "বাকি", "Done" to "সম্পন্ন", "Important" to "গুরুত্বপূর্ণ",
    "Edit phase" to "ধাপ সম্পাদনা", "Delete phase" to "ধাপ মুছুন", "Edit section" to "বিভাগ সম্পাদনা", "Delete section" to "বিভাগ মুছুন",
    "Phase" to "ধাপ", "Section" to "বিভাগ", "Task" to "কাজ", "Law" to "আইন", "Add item" to "আইটেম যোগ করুন", "Enter the task" to "কাজের বিবরণ লিখুন",
    "Nothing to print yet" to "প্রিন্ট করার মতো কিছু নেই", "Deadline text (informational only)" to "সময়সীমার বিবরণ (শুধু তথ্যের জন্য)",
    "Item number" to "আইটেম নম্বর", "Title" to "শিরোনাম", "Law / regulation" to "আইন / বিধিমালা", "Due date (set manually)" to "নির্ধারিত তারিখ (নিজে দিন)",
    "Completed date" to "সম্পন্নের তারিখ", "Select date" to "তারিখ নির্বাচন", "Clear" to "মুছুন", "Responsible person" to "দায়িত্বপ্রাপ্ত ব্যক্তি",
    "Status" to "অবস্থা", "Delete item" to "আইটেম মুছুন", "Review changes" to "পরিবর্তন পর্যালোচনা", "No changes to save" to "সংরক্ষণের জন্য কোনো পরিবর্তন নেই",
    "Enter a valid item number" to "সঠিক আইটেম নম্বর লিখুন", "The title cannot be empty" to "শিরোনাম খালি রাখা যাবে না", "Save changes" to "পরিবর্তন সংরক্ষণ",
    "Empty" to "খালি", "Yes" to "হ্যাঁ", "No" to "না", " in Bangla" to " বাংলায়",
    "Cancel" to "বাতিল", "A new version is ready. Install it now?" to "নতুন সংস্করণ প্রস্তুত। এখনই ইনস্টল করবেন?", "Update" to "আপডেট",
    "Annual General Meeting (AGM) Compliance Checklist" to "বার্ষিক সাধারণ সভা (এজিএম) কমপ্লায়েন্স চেকলিস্ট"
)
