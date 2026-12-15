package com.smartcart.app.viewmodel

/**
 * ראשי התיבות של שם, לתמונת הפרופיל (מסך 06) ולמשתתפות (מסך 10):
 * האות הראשונה של כל אחת משתי המילים הראשונות ("יסכה נגוסה" ← "ינ").
 * לשם של מילה אחת, האות הראשונה שלו בלבד. לשם ריק, מחרוזת ריקה.
 */
fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }
