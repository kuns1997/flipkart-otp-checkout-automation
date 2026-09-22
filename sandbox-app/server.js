require('dotenv').config();

const express = require('express');
const session = require('express-session');
const crypto = require('crypto');
const path = require('path');

const app = express();
const PORT = process.env.PORT || 4000;

const VALID_TEST_CARD = '4111111111111111';

app.set('view engine', 'ejs');
app.set('views', path.join(__dirname, 'views'));
app.use(express.urlencoded({ extended: true }));
app.use(express.static(path.join(__dirname, 'public')));
app.use(session({
    secret: process.env.SESSION_SECRET || 'sandbox-dev-secret',
    resave: false,
    saveUninitialized: true,
    // In-memory store is fine: this is a single-user local sandbox for test automation,
    // not a production session store.
}));

// ---------------------------------------------------------------------
// Dummy/test payment gateway simulator.
//
// This sandbox intentionally covers ONLY the payment step. Login, product
// search, cart, and checkout/address all run against the real Flipkart site
// (see LoginPage/ProductPage/CartPage/CheckoutPage) - real Flipkart has no
// test payment gateway, so once checkout/order-summary is verified there,
// the automation deliberately navigates here instead of submitting a real
// card to Flipkart's actual payment processor. Amount/product/address are
// passed in as query params, captured on the real Flipkart pages.
// ---------------------------------------------------------------------
app.get('/payment', (req, res) => {
    const amount = parseFloat(req.query.amount || '0');
    const productName = req.query.productName || '';
    const addressSummary = req.query.addressSummary || '';

    res.render('payment', {
        amount,
        productName,
        addressSummary,
        paymentError: false,
    });
});

app.post('/payment/submit', (req, res) => {
    const { amount, productName, addressSummary, cardNumber } = req.body;
    const numericAmount = parseFloat(amount || '0');

    // Idempotency guard: a retry/duplicate submit after a successful payment
    // must never create a second order.
    if (req.session.order) {
        return res.redirect('/confirmation');
    }

    if (cardNumber !== VALID_TEST_CARD) {
        return res.status(402).render('payment', {
            amount: numericAmount,
            productName,
            addressSummary,
            paymentError: true,
        });
    }

    const order = {
        id: 'OD' + crypto.randomInt(100000000, 999999999),
        status: 'Confirmed',
        amount: numericAmount,
        timestamp: new Date().toISOString(),
        productName,
        addressSummary,
    };
    req.session.order = order;

    res.redirect('/confirmation');
});

app.get('/confirmation', (req, res) => {
    if (!req.session.order) {
        return res.status(404).send('No order in this session. Submit payment first via /payment.');
    }
    res.render('confirmation', { order: req.session.order });
});

app.get('/', (req, res) => res.redirect('/payment'));

app.listen(PORT, () => {
    console.log(`Flipkart payment sandbox running at http://localhost:${PORT}/payment`);
});
